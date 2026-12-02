package id.anteraja.cetakawb

enum class BarcodeType(val code: String, val label: String) {
    CODE_128("CODE_128", "Code 128"),
    ITF("ITF", "ITF");

    companion object {
        fun fromCode(code: String?): BarcodeType {
            return values().firstOrNull { it.code.equals(code, ignoreCase = true) } ?: CODE_128
        }
    }
}
