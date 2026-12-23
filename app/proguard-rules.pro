-keepattributes *Annotation*, InnerClasses, Signature
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn okhttp3.internal.platform.**

# A parte da interface que descreve a tela a um leitor: o nome deste campo precisa ficar inteiro para system/Reader.kt encontrá-lo.
-keepclassmembers class androidx.compose.ui.platform.AndroidComposeViewAccessibilityDelegateCompat { java.util.List _enabledServices; }
