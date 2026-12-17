package id.vyora.runner;
final class RetryPolicy {
    static final int MAX_RETRIES=3;
    static final long DELAY_MS=5000;
    // npm start can have a tree of descendants; don't automatically launch
    // another copy after npm exits. Auto-restart applies to direct JS Start.
    static boolean shouldRetry(boolean enabled,boolean stopping,String operation,int exit,int retries) {
        return enabled&&!stopping&&"start".equals(operation)&&exit!=0&&retries<MAX_RETRIES;
    }
}
