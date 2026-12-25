package com.bolbuddy

import com.bolbuddy.core.data.BookEntity
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.ChapterSummary
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.PageLook
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.home.SubjectsDrillLevel
import com.bolbuddy.ui.reports.ReportPage
import com.bolbuddy.ui.reports.ReportsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPhase4Tests {

    @Test
    fun `home ui state knows the books of a class, the classes with books and the next table`() {
        val uiState = HomeUiState(
            profile = KidProfileEntity(
                id = 1L,
                name = "Aarav",
                activeClass = "Class 2",
            ),
            allSubjects = listOf(
                SubjectEntity(id = 1L, profileId = 1L, name = "Maths", languageTag = "en", classLabel = "Class 2"),
                SubjectEntity(id = 2L, profileId = 1L, name = "English", languageTag = "en", classLabel = "Class 2"),
                SubjectEntity(id = 3L, profileId = 1L, name = "Maths", languageTag = "en", classLabel = "Class 3"),
            ),
            masteredTableNumbers = setOf(2, 3, 7),
        )

        assertEquals(2, uiState.activeClassSubjects.size)
        assertEquals(listOf("Class 2", "Class 3"), uiState.classesWithBooks)
        assertEquals("Class 2", uiState.booksClass)
        assertEquals("Class 3", uiState.copy(viewedClass = "Class 3").booksClass)
        assertEquals("Class 2", uiState.copy(viewedClass = "Class 3").activeClass)
        assertEquals(4, uiState.nextTable)
        assertNull(uiState.copy(masteredTableNumbers = (2..20).toSet()).nextTable)
    }

    @Test
    fun `books are only shown in a subject that has several, and the open one decides the chapters`() {
        val chapters = listOf("Light" to 10L, "Acids" to 11L).map { (title, bookId) -> ChapterSummary(bookId, title, 0, 0, 0, false, null, bookId = bookId) }
        val whole = HomeUiState(subjectChapters = chapters, subjectBooks = listOf(BookEntity(10L, 1L)))
        assertEquals(emptyList<BookEntity>(), whole.shelf)
        assertEquals(chapters, whole.openBookChapters)

        val divided = whole.copy(subjectBooks = listOf(BookEntity(10L, 1L, "Physics"), BookEntity(11L, 1L, "Chemistry")))
        assertEquals("Physics", divided.openBook?.title)
        assertEquals(listOf("Light"), divided.openBookChapters?.map { it.title })
        assertEquals(listOf("Acids"), divided.copy(selectedBookId = 11L).openBookChapters?.map { it.title })
        assertEquals("a deleted book falls back to the first", "Physics", divided.copy(selectedBookId = 99L).openBook?.title)
        assertNull(divided.copy(subjectChapters = null).openBookChapters)
    }

    @Test
    fun `the pages look different for the youngest and the oldest children`() {
        val looks = ClassCatalog.ALL_CLASSES.groupBy(ClassCatalog::lookOf)
        assertEquals(1, looks.getValue(PageLook.LITTLE).size)
        assertEquals("Class 1" to "Class 8", looks.getValue(PageLook.NOTEBOOK).let { it.first() to it.last() })
        assertEquals("Class 9" to "Class 12", looks.getValue(PageLook.SENIOR).let { it.first() to it.last() })
    }

    @Test
    fun `reports go up one page at a time, and never show a page whose book is gone`() {
        val open = HomeUiState(
            selectedTab = HomeTab.REPORTS,
            allSubjects = listOf(SubjectEntity(id = 1L, profileId = 1L, name = "English")),
            chapters = listOf(Chapter(id = 5L, subjectId = 1L, title = "The Banyan Tree")),
            reports = ReportsState(page = ReportPage.Chapter(5L)),
        )
        assertEquals(ReportPage.Chapter(5L), open.openReport)
        assertEquals(ReportPage.Book(1L), open.reportAbove)
        assertEquals(ReportPage.Overview, open.copy(reports = ReportsState(page = open.reportAbove)).reportAbove)
        assertEquals(ReportPage.Book(null), open.copy(reports = ReportsState(page = ReportPage.Table(7))).reportAbove)

        assertEquals(ReportPage.Overview, open.copy(chapters = emptyList()).openReport)
        assertEquals(ReportPage.Overview, open.copy(allSubjects = emptyList(), reports = ReportsState(page = ReportPage.Book(1L))).openReport)
        assertNull(open.copy(selectedTab = HomeTab.HOME).openReport)
    }

    @Test
    fun `a deleted book or chapter falls back to the shelf instead of an empty page`() {
        val open = HomeUiState(
            selectedTab = HomeTab.BOOKS,
            subjectsDrillLevel = SubjectsDrillLevel.CHAPTER_DETAIL,
            allSubjects = listOf(SubjectEntity(id = 1L, profileId = 1L, name = "English")),
            chapters = listOf(Chapter(id = 5L, subjectId = 1L, title = "The Banyan Tree")),
            selectedSubjectId = 1L,
            selectedChapterId = 5L,
        )
        assertTrue(open.isInsideBook)
        assertFalse(open.copy(chapters = emptyList()).isInsideBook)
        assertFalse(open.copy(selectedTab = HomeTab.HOME).isInsideBook)
        val subjectPage = open.copy(subjectsDrillLevel = SubjectsDrillLevel.SUBJECT_CHAPTERS, selectedChapterId = null)
        assertTrue(subjectPage.isInsideBook)
        assertFalse(subjectPage.copy(allSubjects = emptyList()).isInsideBook)
    }
}
