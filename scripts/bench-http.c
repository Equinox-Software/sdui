/*
 * Tiny keep-alive HTTP/1.1 load generator for scripts/bench-server.sh.
 *
 * Usage: bench-http HOST PORT METHOD PATH TOKEN SECONDS CONCURRENCY [BUST]
 *   TOKEN "-" means no Authorization header.
 *   BUST=1 sends a distinct body field {"_b":"<counter>"} on every request,
 *   bypassing response/page caches so the render+serialize path is measured
 *   instead of the cache-hit path.
 *
 * Prints one line:
 *   METHOD PATH: <req/s> req/s (<count> req, <errors> errors, <bytes> B/resp)
 *
 * It reads responses strictly (Content-Length required) and enables
 * TCP_QUICKACK so tiny responses are not delayed by Nagle/delayed-ACK.
 */
#define _GNU_SOURCE
#include <arpa/inet.h>
#include <errno.h>
#include <netinet/tcp.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>

static char *host, *port, *method, *path, *token;
static int concurrency;
static int bust = 0;
static double seconds;
static atomic_long total = 0, errors = 0, bytes_total = 0;

static long long now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000LL + ts.tv_nsec / 1000000LL;
}

static int connect_socket(void) {
    int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) return -1;
    int one = 1;
    setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, &one, sizeof(one));
    struct sockaddr_in addr = {0};
    addr.sin_family = AF_INET;
    addr.sin_port = htons(atoi(port));
    inet_pton(AF_INET, host, &addr.sin_addr);
    if (connect(fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        close(fd);
        return -1;
    }
    return fd;
}

static char *build_request(size_t *len, char **digits_out) {
    const char *body = bust ? "{\"_b\":\"0000000000\"}" : "{}";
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
    char *out = malloc((size_t)n);
    if (!out) return NULL;
    memcpy(out, buf, (size_t)n);
    *len = (size_t)n;
    if (digits_out) {
        char *marker = bust ? strstr(out, "\"_b\":\"") : NULL;
        *digits_out = marker ? marker + 6 : NULL;
    }
    return out;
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

static void *worker(void *arg) {
    (void)arg;
    size_t req_len = 0;
    char *digits = NULL;
    char *req = build_request(&req_len, &digits);
    if (!req) {
        atomic_fetch_add(&errors, 1);
        return NULL;
    }
    long long end = now_ms() + (long long)(seconds * 1000);
    int fd = connect_socket();
    if (fd < 0) {
        atomic_fetch_add(&errors, 1);
        free(req);
        return NULL;
    }
    long sequence = 0;
    while (now_ms() < end) {
        if (digits) {
            long value = sequence++;
            for (int i = 9; i >= 0; i--) {
                digits[i] = (char)('0' + (int)(value % 10));
                value /= 10;
            }
        }
        if (send(fd, req, req_len, MSG_NOSIGNAL) != (ssize_t)req_len) {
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
        atomic_fetch_add(&total, 1);
    }
    if (fd >= 0) close(fd);
    free(req);
    return NULL;
}

int main(int argc, char **argv) {
    if (argc < 7) {
        fprintf(stderr, "usage: %s HOST PORT METHOD PATH TOKEN SECONDS [CONCURRENCY] [BUST]\n", argv[0]);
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
    if (concurrency < 1 || seconds <= 0) return 2;

    pthread_t *threads = malloc(sizeof(pthread_t) * (size_t)concurrency);
    if (!threads) return 1;
    long long start = now_ms();
    for (int i = 0; i < concurrency; i++) pthread_create(&threads[i], NULL, worker, NULL);
    for (int i = 0; i < concurrency; i++) pthread_join(threads[i], NULL);
    double elapsed = (now_ms() - start) / 1000.0;
    if (elapsed <= 0) elapsed = 0.001;
    long t = atomic_load(&total);
    printf(
        "%s %s: %.0f req/s (%.0f req, %ld errors, %.0f B/resp)\n",
        method, path, (double)t / elapsed, (double)t, atomic_load(&errors),
        t ? (double)atomic_load(&bytes_total) / (double)t : 0.0);
    free(threads);
    return 0;
}
