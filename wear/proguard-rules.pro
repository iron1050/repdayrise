# Kotlin serialization keeps its own rules via the library; nothing in the watch app is looked up by name at runtime
# beyond the manifest-declared services, which AGP keeps already.
-keepattributes *Annotation*, InnerClasses, Signature
