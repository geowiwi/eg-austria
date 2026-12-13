# No reflection-based serialization is used; defaults are sufficient.
# Glance instantiates widget tap callbacks by class name.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
