package io.github.rothes.esu.core.util.java

import io.github.rothes.esu.core.util.UnsafeUtils.handleOverride

object ThreadLocalUtils {

    private val THREAD_LOCAL_REMOVE = ThreadLocal::class.java.getDeclaredMethod("remove", Thread::class.java).handleOverride()

    @JvmStatic fun removeThreadLocal(thread: Thread, threadLocal: ThreadLocal<*>) {
        THREAD_LOCAL_REMOVE.invokeExact(threadLocal, thread)
    }

}