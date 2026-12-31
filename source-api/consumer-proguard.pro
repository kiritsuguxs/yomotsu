-keep class eu.kanade.tachiyomi.source.model.** { public protected *; }
-keep class eu.kanade.tachiyomi.source.online.** { public protected *; }
-keep class eu.kanade.tachiyomi.source.** extends eu.kanade.tachiyomi.source.Source { public protected *; }
-keep class eu.kanade.tachiyomi.animesource.** { *; }
-keep interface eu.kanade.tachiyomi.animesource.** { *; }
-keep class * implements eu.kanade.tachiyomi.animesource.AnimeSource { *; }
-keep class eu.kanade.tachiyomi.novelsource.** { *; }
-keep interface eu.kanade.tachiyomi.novelsource.** { *; }
-keep class * implements eu.kanade.tachiyomi.novelsource.NovelSource { *; }

# Types extensions implement, extend or construct
-keep class eu.kanade.tachiyomi.animesource.AnimeSource { public protected *; }
-keep class eu.kanade.tachiyomi.animesource.AnimeSource$DefaultImpls { public protected *; }
-keep class eu.kanade.tachiyomi.animesource.AnimeCatalogueSource { public protected *; }
-keep class eu.kanade.tachiyomi.animesource.AnimeCatalogueSource$DefaultImpls { public protected *; }
-keep class eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource { public protected *; }
-keep class eu.kanade.tachiyomi.animesource.AnimeSourceFactory { public protected *; }
-keep class eu.kanade.tachiyomi.animesource.UnmeteredSource { public protected *; }

# Final classes and top-level functions extensions call into
-keep,allowoptimization class eu.kanade.tachiyomi.AppInfo { public protected *; }
-keep,allowoptimization class eu.kanade.tachiyomi.network.HttpException { public protected *; }
-keep,allowoptimization class eu.kanade.tachiyomi.network.JavaScriptEngine { public protected *; }
-keep,allowoptimization class eu.kanade.tachiyomi.network.NetworkHelper { public protected *; }
-keep,allowoptimization class eu.kanade.tachiyomi.network.OkHttpExtensionsKt { public protected *; }
-keep,allowoptimization class eu.kanade.tachiyomi.network.RequestsKt { public protected *; }
-keep,allowoptimization class eu.kanade.tachiyomi.network.interceptor.RateLimitInterceptorKt { public protected *; }
-keep,allowoptimization class eu.kanade.tachiyomi.network.interceptor.SpecificHostRateLimitInterceptorKt { public protected *; }
-keep,allowoptimization class eu.kanade.tachiyomi.util.JsoupExtensionsKt { public protected *; }
