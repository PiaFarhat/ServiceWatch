
package com.servicewatch.sdk;

record LogEvent(
        String timestamp,
        String severity,
        String message
) {
}
