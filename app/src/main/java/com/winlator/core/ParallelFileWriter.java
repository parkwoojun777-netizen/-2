package com.winlator.core;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

/**
 * Writes the files of an archive on several threads while the caller goes on decompressing the next ones.
 * All methods have to be called by the same thread.
 */
class ParallelFileWriter implements Closeable {
    private static final int NUM_THREADS = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
    /** Larger files are written by the caller, so that they do not have to fit into the memory. */
    private static final int MAX_FILE_SIZE = 8 * 1024 * 1024;
    private static final int MAX_PENDING_SIZE = 32 * 1024 * 1024;
    private final ExecutorService executor = Executors.newFixedThreadPool(NUM_THREADS);
    private final Semaphore freeSize = new Semaphore(MAX_PENDING_SIZE);
    private final HashSet<String> paths = new HashSet<>();
    private final DataDirPatcher dataDirPatcher;
    private final Callback<File> onFileWritten;
    private volatile boolean failed = false;

    /** The callback is called for every complete file, mostly on other threads. */
    ParallelFileWriter(DataDirPatcher dataDirPatcher, Callback<File> onFileWritten) {
        this.dataDirPatcher = dataDirPatcher;
        this.onFileWritten = onFileWritten;
    }

    /** Reads a file of the given size from the stream. Returns false if this or an earlier file could not be written. */
    boolean write(final File file, InputStream inStream, long size) throws IOException {
        // A file that occurs twice must end up with the later content.
        if (!paths.add(file.getPath())) waitForPendingFiles();

        if (size > MAX_FILE_SIZE) {
            try (FileOutputStream outStream = new FileOutputStream(file)) {
                if (!dataDirPatcher.copy(inStream, outStream)) failed = true;
            }
            if (!failed) onFileWritten.call(file);
            return !failed;
        }

        final byte[] data = new byte[(int)size];
        int length = 0;
        while (length < data.length) {
            int amountRead = inStream.read(data, length, data.length - length);
            if (amountRead == -1) throw new IOException("Unexpected end of "+file.getName());
            length += amountRead;
        }

        final int pendingSize = Math.max(data.length, 1);
        freeSize.acquireUninterruptibly(pendingSize);
        executor.execute(() -> {
            try {
                dataDirPatcher.patch(data, data.length);
                try (FileOutputStream outStream = new FileOutputStream(file)) {
                    outStream.write(data);
                }
                onFileWritten.call(file);
            }
            catch (IOException e) {
                failed = true;
            }
            finally {
                freeSize.release(pendingSize);
            }
        });
        return !failed;
    }

    private void waitForPendingFiles() {
        freeSize.acquireUninterruptibly(MAX_PENDING_SIZE);
        freeSize.release(MAX_PENDING_SIZE);
    }

    /** Waits until everything is written. */
    @Override
    public void close() throws IOException {
        waitForPendingFiles();
        executor.shutdown();
        if (failed) throw new IOException("Unable to write all files");
    }
}
