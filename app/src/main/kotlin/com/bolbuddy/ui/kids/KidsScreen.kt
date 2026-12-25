package com.bolbuddy.ui.kids

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.AddPlace
import com.bolbuddy.ui.components.NotebookLabel
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.notebookCover
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.components.rememberParentCheck
import com.bolbuddy.ui.components.spokenList
import com.bolbuddy.ui.home.classNumber
import com.bolbuddy.ui.home.subjectVisualStyle
import com.bolbuddy.ui.theme.BolBuddyColors

/** The covers of the children's own books, one after the other: the look of a subject and how crooked the book lies. */
private val KidCovers = listOf(
    PracticeDataRepository.SUBJECT_ENGLISH to -1.2f,
    PracticeDataRepository.SUBJECT_HINDI to 0.8f,
    "Science" to -0.6f,
    PracticeDataRepository.SUBJECT_MATHS to 1f,
)

/** "Who is studying?": every child opens the book with their own name. */
@Composable
fun KidsScreen(
    kids: List<KidProfileEntity>,
    studyingKidId: Long?,
    isLocked: Boolean,
    onStudy: (kidId: Long) -> Unit,
    onAddKid: (name: String, classLabel: String) -> Unit,
    onOpenParents: () -> Unit,
    onBack: () -> Unit,
    ttsEngine: TtsEngine? = null,
) {
    val reader = rememberPageReader(ttsEngine)
    val parentCheck = rememberParentCheck()
    var isAdding by rememberSaveable { mutableStateOf(false) }
    val addText = stringResource(R.string.kid_add)
    val parentsText = stringResource(R.string.kid_parents)
    val incomplete = stringResource(R.string.kid_incomplete)

    Column(modifier = Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding().imePadding()) {
        PageHeader(
            title = stringResource(R.string.kids_title),
            subtitle = null,
            pageText = if (kids.isEmpty()) null else stringResource(R.string.kids_read, spokenList(kids.map { it.name })),
            reader = reader,
            onBack = onBack,
            color = BolBuddyColors.NeutralInk,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            kids.forEachIndexed { index, kid ->
                val (subject, tilt) = KidCovers[index % KidCovers.size]
                KidBook(kid, subject, tilt, isStudying = kid.id == studyingKidId, onOpen = { onStudy(kid.id) })
            }
            AddPlace(
                text = addText,
                onAdd = { if (isAdding) isAdding = false else parentCheck.ask(addText, isLocked) { isAdding = true } },
                modifier = Modifier.testTag("add_kid"),
            )
            if (isAdding) {
                KidForm(
                    onSave = { name, classLabel ->
                        isAdding = false
                        onAddKid(name, classLabel)
                    },
                    onIncomplete = {
                        reader.stop()
                        reader.toggle(incomplete)
                    },
                    modifier = Modifier.background(BolBuddyColors.CardSurface, RoundedCornerShape(16.dp)).padding(14.dp),
                )
            }
        }
        PlainButton(
            text = parentsText,
            onClick = { parentCheck.ask(parentsText, isNeeded = true, onOpenParents) },
            icon = R.drawable.ic_lock,
            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("open_parents"),
        )
    }
}

@Composable
private fun KidBook(kid: KidProfileEntity, subject: String, tilt: Float, isStudying: Boolean, onOpen: () -> Unit) {
    val style = subjectVisualStyle(subject)
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .rotate(tilt)
            .notebookCover(style.cover, style.ruling)
            .clickable(onClick = onOpen)
            .semantics { selected = isStudying }
            .testTag("kid_${kid.id}")
            .padding(start = 30.dp, end = 18.dp, top = 16.dp, bottom = 16.dp),
    ) {
        NotebookLabel(
            listOf(
                stringResource(R.string.label_name) to kid.name,
                stringResource(R.string.label_class) to classNumber(kid.activeClass),
            ),
            modifier = Modifier.weight(1f),
        )
        Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = Color.White)
    }
}
