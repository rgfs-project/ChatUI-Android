# Native code reads and writes these classes' fields and calls their constructors by name.
-keep class org.kiwix.** { *; }
-keep class com.google.ai.edge.litertlm.** { *; }

# The llama.cpp bridge: JNI binds LlamaNative's methods by name and calls PieceCallback.onPiece.
-keep class com.rgfs.chatui.llm.llama.LlamaNative { *; }
-keep interface com.rgfs.chatui.llm.llama.LlamaNative$PieceCallback { *; }

# The Anthropic SDK reads and writes its models with Jackson, by reflection.
-keep class com.anthropic.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class kotlin.Metadata { *; }
# Referenced only by SDK features the app doesn't use (structured outputs, tracing) or by desktop Java.
-dontwarn com.google.auto.value.**
-dontwarn java.beans.**
-dontwarn java.lang.reflect.AnnotatedType
-dontwarn java.lang.reflect.AnnotatedParameterizedType
