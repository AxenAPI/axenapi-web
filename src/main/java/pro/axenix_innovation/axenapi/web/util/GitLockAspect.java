package pro.axenix_innovation.axenapi.web.util;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Aspect that acquires a ReentrantLock for beans annotated with {@link WithGitLock}
 * around every public method execution.
 */
@Slf4j
@Aspect
@Component
public class GitLockAspect {

    // Per-bean locks; ConcurrentHashMap for thread-safety (equals-based, which is identity by default)
    private final Map<Object, ReentrantLock> locks = new ConcurrentHashMap<>();

    @Around("execution(public * *(..)) && @within(pro.axenix_innovation.axenapi.web.util.WithGitLock)")
    public Object aroundPublicMethods(ProceedingJoinPoint pjp) throws Throwable {
        Object target = pjp.getTarget();
        if (target == null) {
            return pjp.proceed();
        }

        // Retrieve or create a fair lock per bean instance
        ReentrantLock lock = locks.computeIfAbsent(target, k -> new ReentrantLock(true));

        lock.lock();
        try {
            return pjp.proceed();
        } finally {
            try {
                lock.unlock();
            } catch (IllegalMonitorStateException e) {
                log.warn("GitLockAspect: unlock called without ownership for {}", target, e);
            }
        }
    }
}
