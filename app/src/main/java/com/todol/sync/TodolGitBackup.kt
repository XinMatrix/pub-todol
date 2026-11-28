package com.todol.sync

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.dircache.DirCache
import org.eclipse.jgit.dircache.DirCacheEditor
import org.eclipse.jgit.dircache.DirCacheEntry
import org.eclipse.jgit.lib.CommitBuilder
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.FileMode
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.transport.CredentialsProvider
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import java.io.File

internal object TodolGitBackup {
    fun push(
        directory: File, remote: String, branch: String, credentials: CredentialsProvider?,
        records: Map<String, ByteArray>, installation: String? = null,
    ): Boolean {
        val head = "refs/heads/" + branch
        require(Repository.isValidRefName(head))
        val tracking = "refs/remotes/todol/target"
        val local = "refs/heads/todol-upload"
        val person = PersonIdent("TODOL", "todol@localhost")
        Git.init().setBare(true).setDirectory(directory).call().use { git ->
            repeat(3) {
                val remoteHeads = Git.lsRemoteRepository().setRemote(remote).setHeads(true)
                    .setCredentialsProvider(credentials).setTimeout(45).call()
                val exists = remoteHeads.any { it.name == head }
                if (exists) {
                    git.fetch().setRemote(remote).setRefSpecs(RefSpec("+" + head + ":" + tracking))
                        .setCredentialsProvider(credentials).setTimeout(45).call()
                }
                val repo = git.repository
                val base = if (exists) checkNotNull(repo.resolve(tracking)) else null
                val commit = buildCommit(repo, base, records, person, installation) ?: return false
                repo.updateRef(local).apply { setNewObjectId(commit) }.forceUpdate()
                val statuses = git.push().setRemote(remote).setRefSpecs(RefSpec(local + ":" + head))
                    .setCredentialsProvider(credentials).setTimeout(90).call()
                    .flatMap { result -> result.remoteUpdates.map { it.status } }
                if (statuses.isNotEmpty() && statuses.all {
                        it == RemoteRefUpdate.Status.OK || it == RemoteRefUpdate.Status.UP_TO_DATE
                    }) return true
                check(RemoteRefUpdate.Status.REJECTED_NONFASTFORWARD in statuses ||
                    RemoteRefUpdate.Status.REJECTED_REMOTE_CHANGED in statuses) { "仓库拒绝写入，请检查令牌和分支权限" }
            }
        }
        error("仓库正在更新，稍后可重试")
    }

    private fun buildCommit(
        repo: Repository, base: ObjectId?, records: Map<String, ByteArray>, person: PersonIdent, installation: String?,
    ): ObjectId? {
        RevWalk(repo).use { walk ->
            val oldTree = base?.let { walk.parseCommit(it).tree }
            val cache = if (oldTree == null) DirCache.newInCore()
                else DirCache.read(walk.objectReader, oldTree)
            repo.newObjectInserter().use { inserter ->
                val editor = cache.editor()
                if (installation != null) {
                    val legacyPath = Regex("todol/${Regex.escape(installation)}/[0-9a-f]{2}/[0-9a-f]{64}\\.md")
                    for (index in 0 until cache.entryCount) {
                        val old = cache.getEntry(index)
                        if (legacyPath.matches(old.pathString)) {
                            editor.add(DirCacheEditor.DeletePath(old.pathString))
                        }
                    }
                }
                for ((path, content) in records) {
                    val previous = cache.getEntry(path)
                    if (installation != null && previous != null) {
                        val prefix = if (path.startsWith("finished/")) BackupDocuments.FINISHED_HEADER else BackupDocuments.NOW_HEADER
                        val firstLine = repo.open(previous.objectId).openStream().bufferedReader(Charsets.UTF_8).use {
                            it.readLine()
                        }
                        check(firstLine?.startsWith(prefix) == true) { "备份路径有同名文件，请先在 Gitee 中移开该文件" }
                    }
                    val objectId = inserter.insert(Constants.OBJ_BLOB, content)
                    editor.add(object : DirCacheEditor.PathEdit(path) {
                        override fun apply(entry: DirCacheEntry) {
                            entry.fileMode = FileMode.REGULAR_FILE
                            entry.setObjectId(objectId)
                        }
                    })
                }
                editor.finish()
                val tree = cache.writeTree(inserter)
                if (tree == oldTree?.id || oldTree == null && records.isEmpty()) return null
                val commit = CommitBuilder().apply {
                    setTreeId(tree)
                    if (base != null) setParentId(base)
                    author = person
                    committer = person
                    message = "TODOL 待办备份"
                }
                val id = inserter.insert(commit)
                inserter.flush()
                return id
            }
        }
    }
}
