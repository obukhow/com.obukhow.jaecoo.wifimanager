# Keep reflective SoftAP helpers used on Desay head units.
-keepclassmembers class * {
    *** setWifiApEnabled(...);
    *** getWifiApEnabled(...);
    *** getWifiApState(...);
    *** getWifiApConfiguration(...);
}
