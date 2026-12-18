package com.umair.storeroom.count

/**
 * Checks what the store keeper scans or types before anything is saved.
 * Pure Kotlin, so every rule and message is covered by plain unit tests.
 */
object CountInput {
    /** Largest count accepted. Anything bigger is almost certainly a typo. */
    const val MAX_QUANTITY = 99_999

    private val ITEM_CODE = Regex("[A-Z]{3}-\\d{3}")

    sealed interface Scan {
        /** The camera saw a barcode but could not read a value from it. */
        data object Unreadable : Scan

        /** A readable barcode that is not a shelf label, e.g. a product's own barcode. */
        data class NotALabel(val raw: String) : Scan

        /** Looks like a shelf label. It may still be a code that no item has. */
        data class Code(val code: String) : Scan
    }

    fun readScan(raw: String?): Scan {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return Scan.Unreadable
        val code = value.uppercase()
        return if (ITEM_CODE.matches(code)) Scan.Code(code) else Scan.NotALabel(value)
    }

    sealed interface Quantity {
        data object Empty : Quantity
        data object NotAWholeNumber : Quantity
        data object Negative : Quantity
        data object TooLarge : Quantity
        data class Valid(val value: Int) : Quantity
    }

    fun readQuantity(text: String): Quantity {
        val value = text.trim()
        return when {
            value.isEmpty() -> Quantity.Empty
            !Regex("-?\\d+").matches(value) -> Quantity.NotAWholeNumber
            value.startsWith("-") && value.trimStart('-', '0').isNotEmpty() -> Quantity.Negative
            value.trimStart('-').trimStart('0').length > 5 -> Quantity.TooLarge
            else -> value.trimStart('-').toInt().let {
                if (it > MAX_QUANTITY) Quantity.TooLarge else Quantity.Valid(it)
            }
        }
    }
}

/** Every message the count screen shows, in one place so they read the same way. */
object Messages {
    const val SCAN_UNREADABLE =
        "The barcode didn't read. Hold the label flat and steady inside the frame, or pick the item from the list."

    fun notALabel(raw: String): String {
        val shown = if (raw.length > 24) raw.take(24) + "…" else raw
        return "\"$shown\" isn't a store room label. Scan the barcode on the shelf label (it looks like STA-001)."
    }

    fun unknownCode(code: String) =
        "No item has the code $code. Check the label, or pick the item from the list."

    const val NO_ITEM = "Scan or pick an item first."
    const val QUANTITY_EMPTY = "Enter how many you counted. If there are none, enter 0."
    const val QUANTITY_NOT_WHOLE = "Enter a whole number, like 12."
    const val QUANTITY_NEGATIVE = "The count can't be less than 0."
    const val QUANTITY_TOO_LARGE = "That's more than 99,999. Check the number."
    const val SAVE_FAILED = "The count wasn't saved. Try again."

    const val NAME_EMPTY = "Enter your name to start the count."

    const val CAMERA_DENIED = "Scanning needs the camera. You can still pick the item from the list."
    const val CAMERA_BLOCKED =
        "Camera access is turned off for this app. Turn it on in Settings, or pick the item from the list."
    const val NO_CAMERA = "This phone has no camera. Pick the item from the list."
    const val CAMERA_FAILED = "The camera couldn't start. Pick the item from the list instead."

    fun saved(quantity: Int, unit: String, name: String) = "Saved: $quantity $unit of $name"

    fun finished(counted: Int, differ: Int) =
        "Count finished: $counted item${if (counted == 1) "" else "s"} counted, " +
            "$differ different from expected."

    fun quantityError(result: CountInput.Quantity): String? = when (result) {
        CountInput.Quantity.Empty -> QUANTITY_EMPTY
        CountInput.Quantity.NotAWholeNumber -> QUANTITY_NOT_WHOLE
        CountInput.Quantity.Negative -> QUANTITY_NEGATIVE
        CountInput.Quantity.TooLarge -> QUANTITY_TOO_LARGE
        is CountInput.Quantity.Valid -> null
    }
}
