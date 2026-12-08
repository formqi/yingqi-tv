package local.footballroom.tv;

final class DanmakuTimeline {
    static final long UNKNOWN = Long.MIN_VALUE;
    private long lastMediaEnd = UNKNOWN;
    private long lastObservation = UNKNOWN;
    private long publicationOffset = UNKNOWN;

    void observe(long mediaEnd, long observedAt) {
        if (lastMediaEnd == UNKNOWN || mediaEnd < lastMediaEnd) {
            lastMediaEnd = mediaEnd;
            lastObservation = observedAt;
            publicationOffset = UNKNOWN;
        } else if (mediaEnd > lastMediaEnd) {
            // The final frame must already exist when a newer playlist becomes visible.
            // Keep the earliest observation so a CDN stall cannot advance the video clock.
            long offset = observedAt - mediaEnd;
            publicationOffset = publicationOffset == UNKNOWN ? offset : Math.min(publicationOffset, offset);
            lastMediaEnd = mediaEnd;
            lastObservation = observedAt;
        }
    }

    long frameTime(long absoluteWindowStart, long relativeWindowStart, long videoPosition, long now) {
        if (absoluteWindowStart != UNKNOWN) return absoluteWindowStart + videoPosition;
        if (publicationOffset == UNKNOWN || now - lastObservation > 15000) return UNKNOWN;
        return relativeWindowStart + videoPosition + publicationOffset;
    }
}
