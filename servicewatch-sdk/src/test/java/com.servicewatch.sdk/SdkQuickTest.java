
package com.servicewatch.sdk;

public class SdkQuickTest {

    public static void main(String[] args)
            throws Exception {

        try (ServiceWatchClient monitor =
                     new ServiceWatchClient(
                             "sales",
                             "localhost",
                             9000,
                             9001
                     )) {

            monitor.info("SDK: Sale completed");
            monitor.warn("SDK: Low stock warning");
            monitor.error("SDK: Payment failed");

            System.out.println("SDK test running...");

            Thread.sleep(25000);
        }

        System.out.println("SDK test finished.");
    }
}
