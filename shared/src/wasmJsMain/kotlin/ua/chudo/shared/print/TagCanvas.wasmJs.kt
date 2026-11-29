package ua.chudo.shared.print

/** Веб не друкує на Brother напряму: браузер не відкриває TCP 9100. */
actual fun newTagCanvas(width: Int, height: Int, fonts: Map<TagFont, ByteArray>): TagCanvas? = null
