package ua.chudo.shared.ui

import androidx.compose.ui.graphics.ImageBitmap
import ua.chudo.shared.print.MonoImage

/** У модулі shared на Android цінники не малюються — у застосунку свій `LabelRenderer`. */
actual fun monoBitmap(img: MonoImage): ImageBitmap? = null
