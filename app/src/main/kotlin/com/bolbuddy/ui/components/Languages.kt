package com.bolbuddy.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bolbuddy.R
import com.bolbuddy.core.domain.PoemTextNormalizer

/** The languages of the app and of its lessons. */
val Languages = listOf(PoemTextNormalizer.LANG_ENGLISH, PoemTextNormalizer.LANG_HINDI)

/** Each language in its own letters. */
@Composable
fun languageName(tag: String): String =
    stringResource(if (tag == PoemTextNormalizer.LANG_HINDI) R.string.language_hindi else R.string.language_english)
