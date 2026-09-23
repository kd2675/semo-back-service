package semo.back.service.feature.activity.biz;

import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Request-scoped, validated intent; never a permission grant or the actor's current role. */
public final class ClubUsageContext {
    public static final String HEADER = "X-Semo-Usage-Mode";
    public static final String ATTRIBUTE = ClubUsageContext.class.getName();

    private ClubUsageContext() {}

    public static String currentMode() {
        if (RequestContextHolder.getRequestAttributes()
                instanceof ServletRequestAttributes attributes) {
            Object value = attributes.getRequest().getAttribute(ATTRIBUTE);

            if ("USER".equals(value) || "ADMIN".equals(value)) {
                return (String) value;
            }
        }

        return null;
    }
}
