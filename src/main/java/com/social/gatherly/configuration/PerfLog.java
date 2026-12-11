package com.social.gatherly.configuration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

//업로드/이벤트 생성 성능 측정용 타이밍 로그 (기본 꺼짐).
//켜기: logging.level.gatherly.perf=DEBUG (예: --logging.level.gatherly.perf=DEBUG 로 실행)
public final class PerfLog {
    public static final Logger LOG = LoggerFactory.getLogger("gatherly.perf");

    private PerfLog() {
    }

    public static boolean enabled() {
        return LOG.isDebugEnabled();
    }

    //System.nanoTime() 으로 잰 시작 시각부터 지금까지의 밀리초
    public static long msSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
