package sdui_frontend.demo

data class Pallet(
    val id: String,
    val sku: String,
    val quantity: Int,
    var location: String? = null,
)

data class StorageLocation(
    val code: String,
    val capacity: Int,
) {
    val pallets = mutableListOf<String>()
    val free: Int get() = capacity - pallets.size
}

/**
 * In-memory warehouse demo: goods are received on a pallet (Corlette) and then
 * put away into storage locations (Stellplatz).
 */
class DemoWarehouse {

    private val pallets = linkedMapOf<String, Pallet>()
    private val locations = linkedMapOf(
        "A-01-1" to StorageLocation("A-01-1", capacity = 2),
        "A-01-2" to StorageLocation("A-01-2", capacity = 2),
        "B-02-1" to StorageLocation("B-02-1", capacity = 1),
    )
    private var palletCounter = 0

    @Synchronized
    fun receive(sku: String, quantity: Int): Pallet =
        Pallet("P-${++palletCounter}", sku, quantity).also { pallets[it.id] = it }

    @Synchronized
    fun putAway(palletId: String, locationCode: String): Result<StorageLocation> {
        val pallet = pallets[palletId] ?: return Result.failure(NoSuchElementException("Unknown pallet $palletId"))
        val location = locations[locationCode] ?: return Result.failure(NoSuchElementException("Unknown location $locationCode"))
        if (location.free <= 0) return Result.failure(IllegalStateException("${location.code} is full"))
        pallet.location?.let { previous -> locations[previous]?.pallets?.remove(palletId) }
        pallet.location = location.code
        location.pallets.add(palletId)
        return Result.success(location)
    }

    @Synchronized
    fun pallets(): List<Pallet> = pallets.values.toList()

    @Synchronized
    fun pallet(id: String): Pallet? = pallets[id]

    @Synchronized
    fun locations(): List<StorageLocation> = locations.values.toList()

    @Synchronized
    fun stock(): Map<String, Int> =
        pallets.values.groupBy { it.sku }.mapValues { (_, entries) -> entries.sumOf { it.quantity } }
}
