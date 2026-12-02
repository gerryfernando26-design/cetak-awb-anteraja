package id.anteraja.cetakawb

enum class BarcodeType(val code: String, val label: String) {
    ITF("ITF", "ITF"),
    CODE_128("CODE_128", "Code 128");

    companion object {
        fun fromCode(code: String?): BarcodeType {
            return values().firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ITF
        }
    }
}
