package com.todol.sync

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.treewalk.TreeWalk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TodolGitBackupTest {
    @get:Rule val directories = TemporaryFolder()

    @Test
    fun backupCreatesSearchableFilesAndKeepsPreviousCommits() {
        val remoteDir = directories.newFolder("remote")
        val note = "todol/phone/ab/note.md"
        val untouched = "todol/other/ed/note.md"
        Git.init().setBare(true).setDirectory(remoteDir).call().use { remote ->
            val url = remoteDir.toURI().toString()
            assertTrue(TodolGitBackup.push(directories.newFolder(), url, "main", null,
                mapOf(note to "原文".toByteArray(), untouched to "另一台手机".toByteArray())))
            assertTrue(TodolGitBackup.push(directories.newFolder(), url, "main", null,
                mapOf(note to "修改后".toByteArray())))
            assertFalse(TodolGitBackup.push(directories.newFolder(), url, "main", null,
                mapOf(note to "修改后".toByteArray())))

            val repo = remote.repository
            RevWalk(repo).use { walk ->
                val head = walk.parseCommit(repo.resolve("refs/heads/main"))
                val previous = walk.parseCommit(head.getParent(0))
                fun text(tree: org.eclipse.jgit.revwalk.RevTree, path: String): String {
                    return TreeWalk.forPath(repo, path, tree).use { entry ->
                        repo.open(entry.getObjectId(0)).bytes.toString(Charsets.UTF_8)
                    }
                }
                assertEquals("修改后", text(head.tree, note))
                assertEquals("另一台手机", text(head.tree, untouched))
                assertEquals("原文", text(previous.tree, note))
            }
        }
    }
}
