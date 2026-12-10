# JADX failure audit: Phase 2

Baseline JADX 1.1.0 reports 388 internal errors; 10 class-save errors logged, plus 176 inline error annotations in 119 saved files. These are different surfaces and **must not be summed or equated**. A later verbose run exposed all 388 per-event log entries; see the [complete event ledger](decompiler-events-388.md), which supersedes the earlier conclusion that the events could not be individually accounted for. The table below remains an inventory of identifiable error-bearing files and failed-save classes. One file may contain multiple error annotations and nested classes. Importance is a conservative heuristic, not ownership attribution. **High confidence** in counted log/output evidence; functional rankings are **low** unless app/data references are explicit.

Alternative run `--no-inline-anonymous --no-debug-info -j 2`, JVM max 2400 MB: reports 125 internal errors, 125 inline error annotations in 110 files and zero class-save error messages. All 10 formerly unsaved outer class paths now exist, but existence does not mean all methods recovered. Concurrent first alternative run was killed; its shell exit code was masked by a trailing tail command. Newer JADX unavailable through attempted release-asset download. No execution or installation of APK.

| Package/class path | Baseline inline error categories (counts) | Alternative output | Functional importance |
|---|---|---|---|
| `androidx/constraintlayout/core/widgets/Flow.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `androidx/core/content/res/FontResourcesParserCompat.java` | StackOverflow in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/bookfusion/android/reader/utils/NativeWrapper.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `com/facebook/appevents/cloudbridge/AppEventsCAPIManager.java` | JadxRuntimeException in pass: CodeShrinkVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/facebook/appevents/iap/InAppPurchaseBillingClientWrapperV5V7.java` | JadxRuntimeException in pass: CodeShrinkVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/facebook/crypto/util/SystemNativeCryptoLibrary.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/facebook/login/GetTokenLoginMethodHandler.java` | JadxRuntimeException in pass: IfRegionVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/facebook/login/LoginManager.java` | JadxRuntimeException in pass: IfRegionVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/google/android/gms/dynamite/DynamiteModule.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/google/android/gms/internal/measurement/zzahb.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/google/android/gms/internal/measurement/zzgs.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/google/android/gms/internal/measurement/zzny.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/google/android/gms/internal/play_billing/zzco.java` | JadxRuntimeException in pass: InitCodeVariables ×1 | present; 1 inline errors | Third party; lower priority |
| `com/google/android/gms/internal/play_billing/zzcv.java` | StackOverflow in pass: RegionMakerVisitor ×2 | present; 2 inline errors | Third party; lower priority |
| `com/google/android/gms/measurement/internal/zzla.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/google/android/gms/measurement/internal/zzof.java` | JadxRuntimeException in pass: SimplifyVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/google/firebase/crashlytics/ndk/CrashpadMain.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `com/google/firebase/sessions/SharedSessionRepositoryImpl.java` | class-save failure; deepest cause in log | present; 0 inline errors | Third party; lower priority |
| `com/google/firebase/sessions/settings/SettingsCacheImpl.java` | class-save failure; deepest cause in log | present; 0 inline errors | Third party; lower priority |
| `eu/buney/kopus/OpusLoader.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown |
| `o/AndroidConceal.java` | Method code generation error ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `o/AppCompatDelegateApi24Impl.java` | JadxRuntimeException in pass: IfRegionVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/AppCompatTextViewSuperCallerApi28.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/AppCompatViewInflaterDeclaredOnClickListener.java` | class-save failure; deepest cause in log | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/AuthProxyOptions.java` | class-save failure; deepest cause in log | present; 0 inline errors | High: direct app/data/reader references |
| `o/BaseMenuPresenter.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/BookCategoriesListConvertertoBookCategoriesListlistType1.java` | Method code generation error ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `o/CustomTabsClient1.java` | JadxOverflowException in pass: RegionMakerVisitor ×3 | present; 3 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/GraphRequestExternalSyntheticLambda0.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/KeepName.java` | class-save failure; deepest cause in log | present; 0 inline errors | High: direct app/data/reader references |
| `o/LanguagesKtsupportedLanguages2.java` | Method generation error ×1; Method generation error: Method args not loaded: o.SearchViewAnimationHelperContainedAnimationDelegate1.6.asInterface(java.lang.Object):java.lang.Object, class status: UNLOADED ×1 | present; 0 inline errors | High: direct app/data/reader references |
| `o/MultiViewUpdateListenerExternalSyntheticLambda2.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/OverwritingInputMerger.java` | Method generation error ×2; Method generation error: Method args not loaded: o.NestfputmodelsBeingBuilt.4.f():int, class status: UNLOADED ×1; Method generation error: Method args not loaded: o.NestfputmodelsBeingBuilt.4.e1(int):byte, class status: UNLOADED ×1 | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/PackageManagerWrapper.java` | class-save failure; deepest cause in log | present; 0 inline errors | High: direct app/data/reader references |
| `o/ScrollFeedbackProviderCompat.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1; StackOverflow in pass: RegionMakerVisitor ×2 | present; 3 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/TaskCompanionExternalSyntheticLambda0.java` | StackOverflow in pass: MarkFinallyVisitor ×2 | present; 2 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/UserManagerCompat.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/ViewModelStoreProviderStateHolder.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/ViewSplineRotationXset.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/ViewStubCompat.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/ViewUtilsOnApplyWindowInsetsListener.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/WindowAreaComponentApi3Requirements.java` | Method generation error ×2; Method generation error: Method args not loaded: o.Nestfgettimer.5.put(java.lang.Object, java.lang.Object):java.lang.Object, class status: UNLOADED ×1; Method generation error: Method args not loaded: o.Nestfgettimer.5.asInterface():void, class status: UNLOADED ×1 | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/accesssetProtocolVersionp.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/addEditTextClipAnimator.java` | Method generation error ×3; Method generation error: Method args not loaded: o.SearchViewAnimationHelperContainedAnimationDelegate1.2.apply(java.lang.Object):V2, class status: UNLOADED ×3 | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/applyDelta.java` | JadxOverflowException in pass: RegionMakerVisitor ×2 | present; 2 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/areItemsTheSame.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/assertNotInLayoutOrScroll.java` | JadxRuntimeException in pass: CodeShrinkVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/calculateShapeAppearanceRoundRectOrPath.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/checkAutoLogAppEventsEnabled.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/clearErrorColors.java` | StackOverflow in pass: MarkFinallyVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/computeScroll.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/createItemSelectedColorStateList.java` | IF instruction can be used only in fallback mode ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/createResponsesFromObject.java` | Method code generation error ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `o/createVariationInstance.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/decodeFromPrefs.java` | Method code generation error ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `o/didCrashOnPreviousExecution.java` | Method generation error ×10; Method generation error: Method args not loaded: o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void, class status: UNLOADED ×5; Method generation error: Method args not loaded: o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void, class status: UNLOADED ×5 | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/drawFillShape.java` | StackOverflow in pass: RegionMakerVisitor ×2 | present; 2 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/enableAutoLogging.java` | JadxRuntimeException in pass: CodeShrinkVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/engineGenerateSeed.java` | Method code generation error ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `o/executeAndWaitImpl.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/forceIntersection.java` | Method generation error ×1; Method generation error: Method args not loaded: o.SearchViewAnimationHelperContainedAnimationDelegate1.8.asBinder(java.lang.Object, java.lang.Object):V2, class status: UNLOADED ×1 | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getAlphaValueAnimator.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getAnalyticsExecutor.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getConfigurationLocales.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getCurrentCollapsedTextColor.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×3 | present; 3 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getDate.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getDialogFeatureConfig.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getDividerAnimator.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getErrorClassification.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getExpandCollapseAnimatorSet.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getFirstBaselineToTopHeight.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getInternalPopup.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getPushNotificationsRegistrationId.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getSafeInsetTop.java` | StackOverflow in pass: MarkFinallyVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getSubErrorCode.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/getTappableElementInsets.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/hasCompatShadow.java` | Method generation error ×1; Method generation error: Method args not loaded: o.getTopRightCornerResolvedSize.2.execute(java.lang.Runnable):void, class status: UNLOADED ×1 | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/hasPermission.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/hideForActionMode.java` | class-save failure; deepest cause in log | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/initializeLib.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/invokeAndReturnWithDefault.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/isAttachedToWindow.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/isChecked.java` | Method code generation error ×2 | present; 2 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/isComplete.java` | class-save failure; deepest cause in log | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/lambdanew0comgoogleandroidmaterialtextfieldEndCompoundLayout.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/logEventImplicitlydefault.java` | Method code generation error ×1; JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 2 inline errors | High: direct app/data/reader references |
| `o/maybeInitializeEagerComponents.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/moveToState.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/newMeRequest.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/onActionModeFinished.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/onAsyncTypefaceReceived.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/onContextStop.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/onEnd.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/onForwardedEvent.java` | Method code generation error ×2 | present; 2 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/onItemVisibleChanged.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/performConfigurationChanged.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/performExpand.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/preparePanel.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/putExpiredPermissions.java` | Method code generation error ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `o/r8lambdagYgWcPQGQo_XrMsriloM1WAYo.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/readResolve.java` | Method generation error ×1; Method generation error: Method args not loaded: o.startHideAnimationTranslate.3.Keep(o.startHideAnimationTranslate, java.lang.CharSequence):java.util.Iterator, class status: UNLOADED ×1 | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/removeItemAtInt.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/reportFullyDrawn.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/scrollUp.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setApplicationId.java` | Method generation error ×1; Method generation error: Method args not loaded: o.SearchViewAnimationHelperContainedAnimationDelegateExternalSyntheticLambda1.asBinder.3.Keep():o.lambdagetDummyTextViewWidthAnimator2comgoogleandroidmaterialsearchSearchViewAnimationHelperContainedAnimationDelegate<K, V>, class status: UNLOADED ×1 | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setFacebookDomain.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×3 | present; 3 inline errors | High: direct app/data/reader references |
| `o/setInsets.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setLines.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setOffscreenPageLimit.java` | Method generation error ×4; Method generation error: Method args not loaded: o.NestfputmodelsBeingBuilt.4.f():int, class status: UNLOADED ×2; Method generation error: Method args not loaded: o.NestfputmodelsBeingBuilt.4.e1(int):byte, class status: UNLOADED ×2 | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setParentCompositionContext.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setSkipScroll.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setSweepAngle.java` | JadxRuntimeException in pass: InitCodeVariables ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setUpDummyToolbarIfNeeded.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setUserData.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setUserIDlambda1.java` | Method code generation error ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `o/setViewText.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/set_uiMediaScopeandroidx_compose_ui_ui.java` | Method code generation error ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/setupTouch.java` | JadxRuntimeException in pass: CodeShrinkVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/updateLastLoggedPurchaseTokens.java` | JadxRuntimeException in pass: CodeShrinkVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/updateLayoutStateToFillStart.java` | JadxRuntimeException in pass: CodeShrinkVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/validatePhotoForApi.java` | class-save failure; deepest cause in log | present; 0 inline errors | High: direct app/data/reader references |
| `o/writeSettingToCache.java` | Method code generation error ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `o/zzaim.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `o/zzais.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/zzdr.java` | JadxOverflowException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | High: direct app/data/reader references |
| `o/zzeu.java` | IndexOutOfBoundsException in pass: RegionMakerVisitor ×1 | present; 1 inline errors | Unknown: obfuscated; not assumed third-party |
| `o/zzsx.java` | class-save failure; deepest cause in log | present; 0 inline errors | Unknown: obfuscated; not assumed third-party |
| `okhttp3/internal/tls/OkHostnameVerifier.java` | JadxRuntimeException in pass: CodeShrinkVisitor ×1 | present; 1 inline errors | Third party; lower priority |
| `okio/internal/ZipFilesKt.java` | Method code generation error ×1 | present; 1 inline errors | Third party; lower priority |

Class-save log deepest cause: recursive anonymous-class inlining (`CodegenException`), supported by representative stack traces. Alternative output removes class-save messages; remaining error annotations still require method-level investigation. Warnings and `Method not decompiled` instruction dumps are additional limitations, not included in this counter. Static Androguard DEX inspection independently checked download and positions instructions; raw analysis remains in excluded `.cache/`.
