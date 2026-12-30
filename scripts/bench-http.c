/*
 * Tiny keep-alive HTTP/1.1 load generator for scripts/bench-server.sh and
 * scripts/bench-ab.py.
 *
 * Usage: bench-http HOST PORT METHOD PATH TOKEN SECONDS [CONCURRENCY] [BUST] [BASE]
 *   TOKEN "-" means no Authorization header.
 *   BUST=1 sends a distinct body field {"_b":"<counter>"} on every request
 *   (globally unique across all workers when BASE is supplied), bypassing
 *   response/page caches so the render+serialize path is measured instead of
 *   the cache-hit path. BASE (optional, default 0) offsets the 16-digit body
 *   counter so separate invocations never reuse the same body values.
 *
 * Prints one line:
 *   METHOD PATH: <req/s> req/s (<count> req, <errors> errors, <bytes> B/resp)
 *   p50=<us>us p95=<us>us p99=<us>us max=<us>us mean=<us>us
 *
 * Workers connect first, synchronize at a barrier, and only then start the
 * measurement window; each response latency is recorded for percentiles.
 * It reads responses strictly (Content-Length required) and enables
 * TCP_QUICKACK so tiny responses are not delayed by Nagle/delayed-ACK.
 */
#define _GNU_SOURCE
#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <time.h>
#include <unistd.h>

static char *host, *port, *method, *path, *token;
static int concurrency;
static int bust = 0;
static double seconds;
static atomic_long total = 0, errors = 0, bytes_total = 0, request_seq = 0;
static const long long BUST_MODULUS = 10000000000000000LL;
static pthread_barrier_t ready_barrier, go_barrier;
static long long start_ns, end_ns;

typedef struct {
    uint64_t *latencies;
    size_t count;
    size_t capacity;
} worker_result;

static long long now_ns(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (long long)ts.tv_sec * 1000000000LL + ts.tv_nsec;
}

static int connect_socket(void) {
    int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) return -1;
    int one = 1;
    setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, &one, sizeof(one));
    struct timeval timeout = { .tv_sec = 5, .tv_usec = 0 };
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof(timeout));
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof(timeout));
    struct sockaddr_in addr = {0};
    addr.sin_family = AF_INET;
    addr.sin_port = htons(atoi(port));
    inet_pton(AF_INET, host, &addr.sin_addr);

    int flags = fcntl(fd, F_GETFL, 0);
    fcntl(fd, F_SETFL, flags | O_NONBLOCK);
    int rc = connect(fd, (struct sockaddr *)&addr, sizeof(addr));
    if (rc < 0 && errno == EINPROGRESS) {
        struct pollfd pfd = { .fd = fd, .events = POLLOUT };
        rc = poll(&pfd, 1, 5000);
        if (rc > 0) {
            int so_error = 0;
            socklen_t length = sizeof(so_error);
            getsockopt(fd, SOL_SOCKET, SO_ERROR, &so_error, &length);
            if (so_error == 0) {
                rc = 0;
            } else {
                errno = so_error;
                rc = -1;
            }
        } else {
            rc = -1;
        }
    }
    fcntl(fd, F_SETFL, flags);
    if (rc < 0) {
        close(fd);
        return -1;
    }
    return fd;
}

static char *build_request(size_t *len, char **digits_out) {
    const char *body = bust ? "{\"_b\":\"0000000000000000\"}" : "{}";
    char auth[4096] = "";
    if (token) {
        snprintf(auth, sizeof(auth), "Authorization: Bearer %s\r\n", token);
    }
    char buf[12288];
    int n = snprintf(
        buf, sizeof(buf),
        "%s %s HTTP/1.1\r\n"
        "Host: %s:%s\r\n"
        "Content-Type: application/json\r\n"
        "Content-Length: %zu\r\n"
        "Accept-Language: en\r\n"
        "X-SDUI-Client-Version: 3\r\n"
        "%s"
        "Connection: keep-alive\r\n\r\n%s",
        method, path, host, port, strlen(body), auth, body);
    if (n <= 0 || (size_t)n >= sizeof(buf)) return NULL;
    char *out = malloc((size_t)n + 1);
    if (!out) return NULL;
    memcpy(out, buf, (size_t)n);
    out[n] = '\0';
    *len = (size_t)n;
    if (digits_out) {
        char *marker = bust ? strstr(out, "\"_b\":\"") : NULL;
        *digits_out = marker ? marker + 6 : NULL;
    }
    return out;
}

static int send_all(int fd, const char *buf, size_t len) {
    size_t sent = 0;
    while (sent < len) {
        ssize_t n = send(fd, buf + sent, len - sent, MSG_NOSIGNAL);
        if (n <= 0) return -1;
        sent += (size_t)n;
    }
    return 0;
}

/* Reads one response; returns 0 on a 200 response, -1 on I/O error or non-200. */
static int read_response(int fd) {
    char buf[16384];
    int header_done = 0, chunked = 0;
    size_t header_end = 0, content_length = 0, got = 0;
    for (;;) {
        ssize_t n = recv(fd, buf, sizeof(buf), 0);
        if (n <= 0) return -1;
        /* Avoid a delayed-ACK stall when the server writes headers and a tiny body separately. */
        int quick = 1;
        setsockopt(fd, IPPROTO_TCP, TCP_QUICKACK, &quick, sizeof(quick));
        if (!header_done) {
            for (ssize_t i = 3; i < n; i++) {
                if (buf[i - 3] == '\r' && buf[i - 2] == '\n' && buf[i - 1] == '\r' && buf[i] == '\n') {
                    header_end = (size_t)i + 1;
                    header_done = 1;
                    break;
                }
            }
            if (header_done) {
                char hdr[16384];
                memcpy(hdr, buf, header_end);
                hdr[header_end] = 0;
                char *save = NULL;
                char *line = strtok_r(hdr, "\r\n", &save);
                int status = 0;
                if (line) sscanf(line, "HTTP/%*s %d", &status);
                if (status != 200) return -1;
                while ((line = strtok_r(NULL, "\r\n", &save)) != NULL) {
                    if (strncasecmp(line, "content-length:", 15) == 0) {
                        content_length = strtoull(line + 15, NULL, 10);
                    } else if (strncasecmp(line, "transfer-encoding:", 18) == 0 && strstr(line, "chunked")) {
                        chunked = 1;
                    }
                }
                got = (size_t)n - header_end;
                if (!chunked && got >= content_length) {
                    atomic_fetch_add(&bytes_total, (long)content_length);
                    return 0;
                }
                if (chunked) return -1; /* processed endpoints always send Content-Length */
            }
        } else {
            got += (size_t)n;
            if (!chunked && got >= content_length) {
                atomic_fetch_add(&bytes_total, (long)content_length);
                return 0;
            }
        }
    }
}

static void record_latency(worker_result *result, uint64_t latency_ns) {
    if (result->count == result->capacity) {
        size_t next = result->capacity ? result->capacity * 2 : 1024;
        uint64_t *grown = realloc(result->latencies, next * sizeof(uint64_t));
        if (!grown) {
            atomic_fetch_add(&errors, 1);
            return;
        }
        result->latencies = grown;
        result->capacity = next;
    }
    result->latencies[result->count++] = latency_ns;
}

static void *worker(void *arg) {
    (void)arg;
    worker_result *result = calloc(1, sizeof(*result));
    if (!result) {
        atomic_fetch_add(&errors, 1);
        pthread_barrier_wait(&ready_barrier);
        pthread_barrier_wait(&go_barrier);
        return NULL;
    }
    size_t req_len = 0;
    char *digits = NULL;
    char *req = build_request(&req_len, &digits);
    if (!req) atomic_fetch_add(&errors, 1);
    int fd = req ? connect_socket() : -1;
    if (req && fd < 0) atomic_fetch_add(&errors, 1);

    pthread_barrier_wait(&ready_barrier);
    pthread_barrier_wait(&go_barrier);

    while (req && fd >= 0 && now_ns() < end_ns) {
        if (digits) {
            long long value = (long long)atomic_fetch_add(&request_seq, 1) % BUST_MODULUS;
            for (int i = 15; i >= 0; i--) {
                digits[i] = (char)('0' + (int)(value % 10));
                value /= 10;
            }
        }
        long long started = now_ns();
        if (send_all(fd, req, req_len) != 0) {
            atomic_fetch_add(&errors, 1);
            close(fd);
            fd = connect_socket();
            if (fd < 0) break;
            continue;
        }
        if (read_response(fd) != 0) {
            atomic_fetch_add(&errors, 1);
            close(fd);
            fd = connect_socket();
            if (fd < 0) break;
            continue;
        }
        record_latency(result, (uint64_t)(now_ns() - started));
        atomic_fetch_add(&total, 1);
    }
    if (fd >= 0) close(fd);
    free(req);
    return result;
}

static int compare_u64(const void *a, const void *b) {
    uint64_t left = *(const uint64_t *)a;
    uint64_t right = *(const uint64_t *)b;
    return (left > right) - (left < right);
}

int main(int argc, char **argv) {
    if (argc < 7) {
        fprintf(stderr, "usage: %s HOST PORT METHOD PATH TOKEN SECONDS [CONCURRENCY] [BUST] [BASE]\n", argv[0]);
        return 2;
    }
    host = argv[1];
    port = argv[2];
    method = argv[3];
    path = argv[4];
    token = strcmp(argv[5], "-") == 0 ? NULL : argv[5];
    seconds = atof(argv[6]);
    concurrency = argc > 7 ? atoi(argv[7]) : 50;
    bust = argc > 8 && (strcmp(argv[8], "1") == 0 || strcmp(argv[8], "bust") == 0);
    if (argc > 9) {
        long long base = strtoll(argv[9], NULL, 10);
        if (base < 0) base = 0;
        atomic_store(&request_seq, base % BUST_MODULUS);
    }
    if (concurrency < 1 || seconds <= 0) return 2;

    if (pthread_barrier_init(&ready_barrier, NULL, (unsigned)concurrency + 1) != 0 ||
        pthread_barrier_init(&go_barrier, NULL, (unsigned)concurrency + 1) != 0) {
        fprintf(stderr, "failed to initialize start barriers\n");
        return 1;
    }
    pthread_t *threads = malloc(sizeof(pthread_t) * (size_t)concurrency);
    worker_result **results = calloc((size_t)concurrency, sizeof(worker_result *));
    if (!threads || !results) return 1;
    for (int i = 0; i < concurrency; i++) {
        if (pthread_create(&threads[i], NULL, worker, NULL) != 0) {
            fprintf(stderr, "failed to create worker %d\n", i);
            return 1;
        }
    }
    pthread_barrier_wait(&ready_barrier);
    start_ns = now_ns();
    end_ns = start_ns + (long long)(seconds * 1000000000.0);
    pthread_barrier_wait(&go_barrier);

    size_t sample_count = 0;
    for (int i = 0; i < concurrency; i++) {
        void *returned = NULL;
        pthread_join(threads[i], &returned);
        results[i] = (worker_result *)returned;
        if (results[i]) sample_count += results[i]->count;
    }
    long long elapsed_ns = now_ns() - start_ns;
    double elapsed = elapsed_ns > 0 ? ((double)elapsed_ns / 1000000000.0) : 0.001;

    uint64_t *samples = sample_count ? malloc(sample_count * sizeof(uint64_t)) : NULL;
    size_t cursor = 0;
    uint64_t sum_ns = 0;
    for (int i = 0; i < concurrency; i++) {
        worker_result *result = results[i];
        if (!result) continue;
        for (size_t j = 0; j < result->count; j++) {
            uint64_t latency = result->latencies[j];
            sum_ns += latency;
            if (samples) samples[cursor++] = latency;
        }
        free(result->latencies);
        free(result);
    }

    long t = atomic_load(&total);
    uint64_t p50 = 0, p95 = 0, p99 = 0, max_latency = 0;
    double mean_us = 0.0;
    if (samples && sample_count > 0) {
        qsort(samples, sample_count, sizeof(uint64_t), compare_u64);
        p50 = samples[(sample_count - 1) * 50 / 100];
        p95 = samples[(sample_count - 1) * 95 / 100];
        p99 = samples[(sample_count - 1) * 99 / 100];
        max_latency = samples[sample_count - 1];
        mean_us = (double)sum_ns / (double)sample_count / 1000.0;
    }
    printf(
        "%s %s: %.0f req/s (%.0f req, %ld errors, %.0f B/resp) p50=%.0fus p95=%.0fus p99=%.0fus max=%.0fus mean=%.0fus\n",
        method, path, (double)t / elapsed, (double)t, atomic_load(&errors),
        t ? (double)atomic_load(&bytes_total) / (double)t : 0.0,
        p50 / 1000.0, p95 / 1000.0, p99 / 1000.0, max_latency / 1000.0, mean_us);
    free(samples);
    free(results);
    free(threads);
    pthread_barrier_destroy(&ready_barrier);
    pthread_barrier_destroy(&go_barrier);
    return 0;
}
