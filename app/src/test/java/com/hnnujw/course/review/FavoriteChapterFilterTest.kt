package com.hnnujw.course.review

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 收藏页章节筛选的单元测试。
 *
 * 与错题本的章节筛选共用同一套口径（空集 = 全部章节、空章节归入「未分章」），
 * 但输入是 ReviewQuestion —— 收藏没有掌握度，不能复用 WrongBookEntry 版本。
 */
class FavoriteChapterFilterTest {

    private fun q(id: String, chapter: String) = ReviewQuestion(
        id = id,
        type = ReviewQuestion.TYPE_SINGLE,
        stem = "题干 $id",
        options = listOf("甲", "乙"),
        answer = "A",
        chapter = chapter,
        bankId = "bank-1"
    )

    @Test
    fun `空章节集合等于全部章节`() {
        val list = listOf(q("a", "第一章"), q("b", "第二章"))
        assertEquals(2, filterFavoriteByChapter(list, emptySet()).size)
    }

    @Test
    fun `按章节筛选只留选中章节`() {
        val list = listOf(q("a", "第一章"), q("b", "第二章"), q("c", "第一章"))
        val ids = filterFavoriteByChapter(list, setOf("第一章")).map { it.id }
        assertEquals(listOf("a", "c"), ids)
    }

    @Test
    fun `多选章节时合并结果`() {
        val list = listOf(q("a", "第一章"), q("b", "第二章"), q("c", "第三章"))
        val ids = filterFavoriteByChapter(list, setOf("第一章", "第三章")).map { it.id }
        assertEquals(listOf("a", "c"), ids)
    }

    @Test
    fun `空章节名归入未分章并能被筛出来`() {
        val list = listOf(q("a", ""), q("b", "第一章"))
        val ids = filterFavoriteByChapter(list, setOf(UNCHAPTERED_LABEL)).map { it.id }
        assertEquals(listOf("a"), ids)
    }

    @Test
    fun `章节统计只包含有收藏的章节并按自然序排列`() {
        val list = listOf(q("a", "第二章"), q("b", "第一章"), q("c", "第一章"))
        val counts = favoriteChapterCounts(list)
        assertEquals(2, counts.size)
        // 自然序：第一章在前（中文数字排序，不是字典序）。
        assertEquals("第一章" to 2, counts[0])
        assertEquals("第二章" to 1, counts[1])
    }

    @Test
    fun `没有收藏时章节统计为空`() {
        assertEquals(0, favoriteChapterCounts(emptyList()).size)
    }
}
