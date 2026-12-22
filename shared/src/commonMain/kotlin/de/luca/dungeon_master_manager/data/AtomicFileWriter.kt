package de.luca.dungeon_master_manager.data

import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID

/**
 * Replaces the file's content in one step: readers and crashes see either the old or the new content,
 * never a truncated file. Symlinks and POSIX permissions of an existing file are kept.
 */
internal fun File.writeBytesAtomically(bytes: ByteArray) {
    val target: Path = if (exists()) toPath().toRealPath() else toPath().toAbsolutePath()
    val replacesExisting = Files.exists(target)
    // A rename would silently replace a read-only file, so check it explicitly
    if (replacesExisting && !Files.isWritable(target)) throw AccessDeniedException(target.toString())

    val temp = target.resolveSibling(".dmm-${UUID.randomUUID()}.tmp")
    try {
        FileChannel.open(temp, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { channel ->
            val buffer = ByteBuffer.wrap(bytes)
            while (buffer.hasRemaining()) channel.write(buffer)
            channel.force(true)
        }
        if (replacesExisting && Files.getFileStore(target).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(temp, Files.getPosixFilePermissions(target))
        }
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        Files.deleteIfExists(temp)
    }
}

internal fun File.writeTextAtomically(text: String) = writeBytesAtomically(text.toByteArray(Charsets.UTF_8))
