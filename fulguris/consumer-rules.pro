# Fulguris (:fulguris): upstream's keep rules for a minified :app (isMinifyEnabled is false today)
-keep class fulguris.settings.fragment.** { *; }
-keep class fulguris.enums.** { *; }
-keep class fulguris.settings.NoYesAsk
-keep class x.** { *; }
-keep class com.google.android.material.bottomsheet.BottomSheetDialog$EdgeToEdgeCallback { private void setPaddingForPosition(android.view.View); }
