package com.ppf.fluxo.util

import android.content.Context
import android.net.Uri
import androidx.annotation.DrawableRes

/** Resuelve recursos locales de la app a URIs que Android Auto puede cargar como iconos. */
object ContentUriResolver {

    /** Devuelve una URI `android.resource://` para el drawable [resourceId]. */
    fun getUriForResource(context: Context, @DrawableRes resourceId: Int): Uri {
        return Uri.parse("android.resource://${context.packageName}/$resourceId")
    }
}
