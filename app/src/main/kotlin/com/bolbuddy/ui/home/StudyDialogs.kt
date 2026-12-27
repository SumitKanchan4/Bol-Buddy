package com.bolbuddy.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.Dropdown
import com.bolbuddy.ui.theme.BolBuddyColors

/** The child's name and class. Tapping it changes the child. */
@Composable
internal fun KidSwitcher(
    activeProfile: KidProfileEntity?,
    onChangeKid: () -> Unit,
    color: Color = BolBuddyColors.DeepBlue,
) {
    Surface(
        onClick = onChangeKid,
        shape = CircleShape,
        color = color,
        contentColor = if (color == BolBuddyColors.DeepBlue) Color.White else BolBuddyColors.NeutralInk,
        modifier = Modifier.testTag("change_kid"),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp),
        ) {
            Text(
                text = activeProfile?.let { stringResource(R.string.kid_and_class, it.name, classTitle(it.activeClass)) }
                    ?: stringResource(R.string.kid_default_name),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                painter = painterResource(R.drawable.ic_down),
                contentDescription = stringResource(R.string.kid_switch),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** A new book. English and Hindi books know their language; for others it is chosen, because Mithu listens in it. */
@Composable
internal fun CreateSubjectDialog(
    classLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, languageTag: String) -> Unit,
) {
    var language by rememberSaveable { mutableStateOf(PoemTextNormalizer.LANG_ENGLISH) }
    NameDialog(
        title = stringResource(R.string.new_book_title, classTitle(classLabel)),
        fields = listOf(NameField(stringResource(R.string.new_book_name), "new_subject_name_input")),
        onDismiss = onDismiss,
        onConfirm = { (name) -> onConfirm(name, ClassCatalog.defaultLanguageForSubject(name, language)) },
    ) { name ->
        if (!ClassCatalog.isFixedLanguageSubject(name)) {
            Dropdown(
                label = stringResource(R.string.new_book_language),
                chosen = language,
                options = listOf(PoemTextNormalizer.LANG_ENGLISH, PoemTextNormalizer.LANG_HINDI),
                name = { stringResource(if (it == PoemTextNormalizer.LANG_HINDI) R.string.new_book_in_hindi else R.string.new_book_in_english) },
                onChoose = { language = it },
                modifier = Modifier.testTag("new_subject_language"),
            )
        }
    }
}

@Composable
internal fun CreateChapterDialog(subjectName: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) = NameDialog(
    title = stringResource(R.string.new_chapter_title, subjectTitle(subjectName)),
    fields = listOf(NameField(stringResource(R.string.new_chapter_name), "new_chapter_name_input")),
    onDismiss = onDismiss,
    onConfirm = { (name) -> onConfirm(name) },
)

/**
 * Another book of a subject, such as Chemistry beside Physics.
 * [mustNameFirst]: there are chapters already, and the book they are in needs a name from now on.
 */
@Composable
internal fun AddBookDialog(subjectName: String, mustNameFirst: Boolean, onDismiss: () -> Unit, onConfirm: (title: String, firstTitle: String?) -> Unit) = NameDialog(
    title = stringResource(R.string.add_book_title, subjectTitle(subjectName)),
    fields = listOfNotNull(
        NameField(stringResource(R.string.add_book_first), "first_book_name_input").takeIf { mustNameFirst },
        NameField(stringResource(R.string.add_book_name), "book_name_input"),
    ),
    onDismiss = onDismiss,
    onConfirm = { names -> onConfirm(names.last(), names.first().takeIf { mustNameFirst }) },
)

/** A new name for a subject, book or chapter. [others] are the names beside it, which it cannot have too. */
@Composable
internal fun RenameDialog(label: String, name: String, others: List<String>, onDismiss: () -> Unit, onConfirm: (String) -> Unit) = NameDialog(
    title = stringResource(R.string.book_rename),
    fields = listOf(NameField(label, "rename_input", name)),
    taken = others,
    onDismiss = onDismiss,
    onConfirm = { (name) -> onConfirm(name) },
    yes = stringResource(R.string.kid_save),
)

internal class NameField(val label: String, val tag: String, val start: String = "")

@Composable
internal fun NameDialog(
    title: String,
    fields: List<NameField>,
    onDismiss: () -> Unit,
    /** Gets one name for each of [fields]. */
    onConfirm: (List<String>) -> Unit,
    yes: String = stringResource(R.string.new_confirm),
    /** Names the first field may not have. */
    taken: List<String> = emptyList(),
    more: @Composable (name: String) -> Unit = {},
) {
    var names by rememberSaveable { mutableStateOf(fields.map { it.start }) }
    val isTaken = taken.any { it.equals(names.first().trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BolBuddyColors.PageBackground,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                fields.forEachIndexed { index, field ->
                    OutlinedTextField(
                        value = names[index],
                        onValueChange = { typed -> names = names.mapIndexed { i, name -> if (i == index) typed else name } },
                        singleLine = true,
                        label = { Text(field.label) },
                        textStyle = MaterialTheme.typography.titleMedium,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        shape = CardShape,
                        modifier = Modifier.fillMaxWidth().testTag(field.tag),
                    )
                }
                if (isTaken) Text(stringResource(R.string.name_taken), style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.RedInk)
                more(names.first())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(names.map { it.trim() }) },
                enabled = names.none { it.isBlank() } && !isTaken,
                modifier = Modifier.testTag("confirm_name"),
            ) {
                Text(yes, style = MaterialTheme.typography.titleSmall)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.new_cancel), style = MaterialTheme.typography.titleSmall) }
        },
    )
}
