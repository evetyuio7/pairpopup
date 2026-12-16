# Keep native entry points if R8 is enabled in a downstream build.
-keep class com.google.ai.edge.litertlm.** { *; }
-keepattributes Signature,RuntimeVisibleAnnotations,AnnotationDefault
