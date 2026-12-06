# Complete baseline JADX error-event ledger

The verbose baseline run (`jadx 1.1.0 --no-res --verbose -j 2`, 2.4 GiB JVM maximum) reports **388 counted events** and emits exactly 388 matching per-event lines: each has error type, target node and DEX. The nonverbose earlier run hid these messages; the previous claim that no per-event ledger could be recovered is superseded. The final list of unique error nodes is smaller than the event count; repeated events are intentionally retained. Ten separate class-save failures and 126,680 warnings are outside this counted ledger. Alternative verbose run with `--no-inline-anonymous --no-debug-info` reports 125 matching events. Event ordering and counts can depend on decompiler settings and concurrency. **High confidence** in recorded log counts, not semantic correctness of decompiled code.

Functional importance is a *triage heuristic*, not an ownership claim: named BookFusion classes and source files containing direct reader/database/worker terms are high candidates; third-party namespaces are lower priority; `o` names without evidence are unknown, even when they resemble library symbols. Targets may include compiler-generated nested classes; source-owner matching uses longest available path and can fail under obfuscation. Alternative column means only that the same target node and DEX still appears among alternative error events, not that it has been semantically repaired.

## Baseline error categories

| Error type | Events |
|---|---:|
| Inner class code generation error | 155 |
| Method generation error | 54 |
| Method generation error: argument metadata unavailable | 54 |
| Method code generation error | 35 |
| IndexOutOfBoundsException in pass: RegionMakerVisitor | 32 |
| JadxOverflowException in pass: RegionMakerVisitor | 32 |
| JadxRuntimeException in pass: CodeShrinkVisitor | 8 |
| StackOverflow in pass: RegionMakerVisitor | 7 |
| StackOverflow in pass: MarkFinallyVisitor | 4 |
| JadxRuntimeException in pass: IfRegionVisitor | 3 |
| JadxRuntimeException in pass: InitCodeVariables | 2 |
| JadxRuntimeException in pass: SimplifyVisitor | 1 |
| IF instruction can be used only in fallback mode | 1 |

## All 388 events

| # | Package / class or method node | DEX | Error type | Alternative | Functional importance |
|---:|---|---|---|---|---|
| 1 | `o.AppCompatDelegateApi24Impl.asBinder(int, o.setPresenter, boolean, o.AlertController, java.lang.Integer, java.util.Map):o.getAutoBatteryNightModeManager` (method) | `classes2.dex` | JadxRuntimeException in pass: IfRegionVisitor | same node has error | Unknown — obfuscated or unmapped |
| 2 | `o.updateLastLoggedPurchaseTokens.f(o.updateLastLoggedPurchaseTokens):int[]` (method) | `classes.dex` | JadxRuntimeException in pass: CodeShrinkVisitor | same node has error | Unknown — obfuscated or unmapped |
| 3 | `com.bookfusion.android.reader.activities.HomeActivity.asBinder` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | High — named app class |
| 4 | `com.bookfusion.android.reader.activities.HomeActivity.e1` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | High — named app class |
| 5 | `o.zzeu.Keep(long, o.updateTabViews, o.configureTab):java.lang.Object` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 6 | `com.facebook.appevents.cloudbridge.AppEventsCAPIManager.getSavedCloudBridgeCredentials$facebook_core_release():java.util.Map<java.lang.String, java.lang.Object>` (method) | `classes2.dex` | JadxRuntimeException in pass: CodeShrinkVisitor | same node has error | Third party / lower priority |
| 7 | `com.facebook.appevents.iap.InAppPurchaseBillingClientWrapperV5V7.onBillingSetupFinished(java.lang.Object[], java.lang.Object[]):void` (method) | `classes2.dex` | JadxRuntimeException in pass: CodeShrinkVisitor | same node has error | Third party / lower priority |
| 8 | `com.facebook.login.LoginManager.retrieveLoginStatusImpl$lambda$4(java.lang.String, com.facebook.login.LoginLogger, com.facebook.LoginStatusCallback, java.lang.String, android.os.Bundle):void` (method) | `classes2.dex` | JadxRuntimeException in pass: IfRegionVisitor | same node has error | Third party / lower priority |
| 9 | `com.facebook.login.GetTokenLoginMethodHandler.getTokenCompleted(com.facebook.login.LoginClient$Request, android.os.Bundle):void` (method) | `classes2.dex` | JadxRuntimeException in pass: IfRegionVisitor | same node has error | Third party / lower priority |
| 10 | `com.google.android.gms.dynamite.DynamiteModule.zza(android.content.Context, java.lang.String, boolean):int` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 11 | `com.google.android.gms.internal.play_billing.zzco.zzg(int, java.lang.Object[], com.google.android.gms.internal.play_billing.zzcc):com.google.android.gms.internal.play_billing.zzco` (method) | `classes2.dex` | JadxRuntimeException in pass: InitCodeVariables | same node has error | Third party / lower priority |
| 12 | `com.google.android.gms.internal.play_billing.zzcv.zzd.zza(com.google.android.gms.internal.play_billing.zzcv, com.google.android.gms.internal.play_billing.zzcu$zzd):com.google.android.gms.internal.play_billing.zzcu$zzd` (method) | `classes2.dex` | StackOverflow in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 13 | `com.google.android.gms.internal.play_billing.zzcv.zzd.zzb(com.google.android.gms.internal.play_billing.zzcv, com.google.android.gms.internal.play_billing.zzcv$zze):com.google.android.gms.internal.play_billing.zzcv$zze` (method) | `classes2.dex` | StackOverflow in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 14 | `eu.buney.kopus.OpusLoader.f(java.lang.String):void` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 15 | `o.preparePanel.asBinder.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 16 | `o.getConfigurationLocales.e1(o.configureTab):java.lang.Object` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 17 | `o.AvailabilityException.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 18 | `o.BaseMenuPresenter.MediaBrowserCompatCustomActionResultReceiver.4.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 19 | `o.CustomTabsClient1.asBinder.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 20 | `o.CustomTabsClient1.Keep(o.r8lambdaZmeORH0b9a1FJ17DY04w0WU6DDE, o.configureTab):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 21 | `o.CustomTabsClient1.f(o.r8lambdaZmeORH0b9a1FJ17DY04w0WU6DDE, boolean, o.onClearCredentiallambda30, boolean, o.configureTab):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 22 | `o.BaseMenuPresenter.IconCompatParcelizer` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 23 | `o.BaseMenuPresenter.f` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 24 | `o.BaseMenuPresenter.MediaSessionCompatResultReceiverWrapper` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 25 | `o.BaseMenuPresenter.MediaBrowserCompatCustomActionResultReceiver` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 26 | `o.UserManagerCompat.e1.4.4.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 27 | `o.scrollUp.write.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 28 | `o.PaintCompat.asBinder` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 29 | `o.Rstring.Keep` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 30 | `o.getDividerAnimator.<init>(o.getDividerAnimator):void` (method) | `classes2.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 31 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.6.asInterface(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 32 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.6.asInterface(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 33 | `o.getAlphaValueAnimator.put(java.lang.Object, java.lang.Object):V` (method) | `classes2.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 34 | `o.UserManagerCompat.f` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 35 | `o.UserManagerCompat.e1` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 36 | `o.onEnd.asBinder(o.onPrepareActionMode, o.AppCompatDelegateImplActionModeCallbackWrapperV91, o.generateConfigDelta_locale, o.setBackgroundResource, o.getListMenuView, java.util.List, java.util.List, java.util.List, boolean):o.setErrorViewTextColor<o.createSeekBar>` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 37 | `o.ViewPropertyAnimatorCompatSet1.asInterface` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 38 | `o.removeItemAtInt.asBinder(o.findItemWithShortcutForKey):com.google.common.util.concurrent.ListenableFuture<java.lang.Void>` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 39 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.2.apply(java.lang.Object):V2` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 40 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.2.apply(java.lang.Object):V2` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 41 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.3.apply(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 42 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.3.apply(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 43 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.5.apply(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 44 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.5.apply(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 45 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.2.apply(java.lang.Object):V2` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 46 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.2.apply(java.lang.Object):V2` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 47 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.2.apply(java.lang.Object):V2` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 48 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.2.apply(java.lang.Object):V2` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 49 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.2.apply(java.lang.Object):V2` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 50 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.2.apply(java.lang.Object):V2` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 51 | `o.setSweepAngle.<clinit>():void` (method) | `classes.dex` | JadxRuntimeException in pass: InitCodeVariables | same node has error | Unknown — obfuscated or unmapped |
| 52 | `o.addSubMenuItem.asBinder` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 53 | `o.calculateShapeAppearanceRoundRectOrPath.asInterface(java.lang.String, java.lang.String, o.configureTab):java.lang.Object` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 54 | `o.checkCompatWrapper.asInterface` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 55 | `o.checkShowingFlags.asInterface` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 56 | `o.clearErrorColors.Keep(java.lang.Class):o.updateTabViews<java.lang.Throwable, java.lang.Throwable>` (method) | `classes2.dex` | StackOverflow in pass: MarkFinallyVisitor | same node has error | Unknown — obfuscated or unmapped |
| 57 | `o.drawFillShape.onTransact.Keep(o.drawFillShape, o.drawFillShape$AudioAttributesImplApi26Parcelizer):o.drawFillShape$AudioAttributesImplApi26Parcelizer` (method) | `classes2.dex` | StackOverflow in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 58 | `o.drawFillShape.onTransact.asBinder(o.drawFillShape, o.drawFillShape$f):o.drawFillShape$f` (method) | `classes2.dex` | StackOverflow in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 59 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 60 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 61 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 62 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 63 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 64 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 65 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 66 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 67 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 68 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 69 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 70 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 71 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 72 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 73 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 74 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 75 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 76 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 77 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 78 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 79 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 80 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.5.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 81 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 82 | `o.CrashlyticsRegistrarExternalSyntheticLambda0.3.Keep(o.checkForUnsentReports, java.lang.Object):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 83 | `o.onActionModeFinished.asInterface(boolean, java.util.List, java.util.Map, java.util.Map, java.util.Map, java.util.List):boolean` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 84 | `o.drawCompatRipple.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 85 | `o.ensureCollapseButtonView.e1` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 86 | `o.ensureCollapseButtonView.asInterface` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 87 | `o.fillStandard.asInterface` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 88 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.8.asBinder(java.lang.Object, java.lang.Object):V2` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 89 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.8.asBinder(java.lang.Object, java.lang.Object):V2` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 90 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.8.asBinder(java.lang.Object, java.lang.Object):V2` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 91 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.8.asBinder(java.lang.Object, java.lang.Object):V2` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 92 | `o.getAppInstanceId.AudioAttributesImplApi21Parcelizer.f` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 93 | `o.getAppInstanceId.MediaBrowserCompatCustomActionResultReceiver.Keep` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 94 | `o.getExpandCollapseAnimatorSet.<init>(android.content.Context):void` (method) | `classes2.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 95 | `o.getInternalPopup.asBinder(o.unregisterDataSetObserver, o.configureTab):java.lang.Object` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 96 | `o.hasPermission.asBinder():void` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 97 | `o.getNumericShortcut.f` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 98 | `o.getRegisterPendingIntent.IconCompatParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 99 | `o.getRegisterPendingIntent.asBinder` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 100 | `o.getRegisterPendingIntent.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 101 | `o.getStrategyType.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 102 | `o.getStrategyType.read` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 103 | `o.getStrategyType.asBinder` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 104 | `o.getStrategyType.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 105 | `o.getStrategyType.f` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 106 | `o.getStrategyType.onTransact` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 107 | `o.getStrategyType.write` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 108 | `o.setUpDummyToolbarIfNeeded.add(java.lang.Object):boolean` (method) | `classes2.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 109 | `o.getTopRightCornerResolvedSize.2.execute(java.lang.Runnable):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 110 | `o.getTopRightCornerResolvedSize.2.execute(java.lang.Runnable):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 111 | `o.getTopRightCornerResolvedSize.2.execute(java.lang.Runnable):void` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 112 | `o.getTopRightCornerResolvedSize.2.execute(java.lang.Runnable):void` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 113 | `o.initCartesian.RemoteActionCompatParcelizer` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 114 | `o.initCartesian.read` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 115 | `o.isChecked.asInterface():void` (method) | `classes2.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 116 | `o.isChecked.e1():boolean` (method) | `classes2.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 117 | `o.setViewText.e1.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 118 | `o.isDragStarted.Keep` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 119 | `o.isItalic.RemoteActionCompatParcelizer` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 120 | `o.localeListForLanguageTags.RemoteActionCompatParcelizer.asInterface` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 121 | `o.localeListForLanguageTags.RemoteActionCompatParcelizer.f` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 122 | `o.methodFinished.e1` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 123 | `o.onClearRestoreCredential.asBinder` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 124 | `o.onItemVisibleChanged.<clinit>():void` (method) | `classes2.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 125 | `o.onPostDraw.asInterface` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 126 | `o.processCodeExchange.asInterface` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 127 | `o.processCodeExchange.f` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 128 | `o.scrollUp.MediaBrowserCompatItemReceiver` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 129 | `o.scrollUp.MediaBrowserCompatSearchResultReceiver` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 130 | `o.scrollUp.onTransact` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 131 | `o.set_uiMediaScopeandroidx_compose_ui_ui.<clinit>():void` (method) | `classes2.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 132 | `o.setupTouch.e1(java.util.List, java.util.List):java.util.List<T>` (method) | `classes2.dex` | JadxRuntimeException in pass: CodeShrinkVisitor | same node has error | Unknown — obfuscated or unmapped |
| 133 | `o.updateCounter.Keep` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 134 | `o.updateCounter.asBinder` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 135 | `o.updateCounter.e1` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 136 | `o.zzais.asInterface(long, o.updateTabViews, o.configureTab):java.lang.Object` (method) | `classes2.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 137 | `o.zzaim.write.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | High candidate — app/data reference |
| 138 | `o.zzaim.MediaBrowserCompatCustomActionResultReceiver` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 139 | `o.zzaim.RemoteActionCompatParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 140 | `o.zzaim.asBinder` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 141 | `o.zzajd.Rattr` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 142 | `o.zzaku.AudioAttributesImplApi26Parcelizer` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 143 | `o.zzaku.MediaMetadataCompat` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 144 | `o.zzakm.addOnTrimMemoryListener` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 145 | `o.zzdr.e1(o.configureTab):java.lang.Object` (method) | `classes2.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | High candidate — app/data reference |
| 146 | `o.zzds._init_lambda3.Keep` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 147 | `o.zzds.r8lambdawJ5MHcSJed_CjC7r4OWD0UxyJsQ.Keep` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 148 | `okhttp3.internal.tls.OkHostnameVerifier.verifyHostname(java.lang.String, java.lang.String):boolean` (method) | `classes2.dex` | JadxRuntimeException in pass: CodeShrinkVisitor | same node has error | Third party / lower priority |
| 149 | `okio.internal.ZipFilesKt.openZip$default(okio.Path, okio.FileSystem, o.updateTabViews, int, java.lang.Object):okio.ZipFileSystem` (method) | `classes2.dex` | Method code generation error | same node has error | Third party / lower priority |
| 150 | `androidx.constraintlayout.core.widgets.Flow.measureAligned(androidx.constraintlayout.core.widgets.ConstraintWidget[], int, int, int, int[]):void` (method) | `classes3.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 151 | `o.MultiViewUpdateListenerExternalSyntheticLambda2.Keep(int):void` (method) | `classes3.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 152 | `o.getCurrentCollapsedTextColor.asBinder():void` (method) | `classes3.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 153 | `o.getCurrentCollapsedTextColor.asInterface():void` (method) | `classes3.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 154 | `o.getCurrentCollapsedTextColor.onTransact():void` (method) | `classes3.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 155 | `com.facebook.crypto.util.SystemNativeCryptoLibrary.e1(java.lang.String):void` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 156 | `com.google.android.gms.internal.measurement.zzahb.zzi(java.lang.Object, byte[], int, int, int, com.google.android.gms.internal.measurement.zzaeh):int` (method) | `classes3.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 157 | `com.google.android.gms.measurement.internal.zzof.zzH(com.google.android.gms.measurement.internal.zzba, com.google.android.gms.measurement.internal.zzt):void` (method) | `classes3.dex` | JadxRuntimeException in pass: SimplifyVisitor | same node has error | Third party / lower priority |
| 158 | `com.google.android.gms.internal.measurement.zzgs.zzv(com.google.android.gms.internal.measurement.zzdd):void` (method) | `classes3.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 159 | `com.google.android.gms.internal.measurement.zzny.zza(android.content.Context):void` (method) | `classes3.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 160 | `com.google.android.gms.measurement.internal.zzla.zza(java.lang.String, int, java.lang.Throwable, byte[], java.util.Map):void` (method) | `classes3.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 161 | `com.google.firebase.crashlytics.ndk.CrashpadMain.asBinder(java.lang.String):void` (method) | `classes3.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 162 | `o.ActivityLifecycleTrackerExternalSyntheticLambda3.asBinder` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 163 | `o.isComplete.onTransact.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes3.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 164 | `o.AppEventsLoggerUtility.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 165 | `o.BottomAppBar2.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 166 | `o.BottomSheetBehaviorBottomSheetCallback.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 167 | `o.BottomSheetBehaviorBottomSheetCallback.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 168 | `o.BottomAppBar5.IconCompatParcelizer.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 169 | `o.BottomAppBar5.AudioAttributesImplApi21Parcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 170 | `o.BottomAppBar5.write` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 171 | `o.BottomSheetDialogFragmentBottomSheetDismissCallback.asBinder` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 172 | `o.BottomSheetDialogFragmentBottomSheetDismissCallback.IconCompatParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 173 | `o.BottomSheetDialogFragmentBottomSheetDismissCallback.RemoteActionCompatParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 174 | `o.BottomSheetDialogFragmentBottomSheetDismissCallback.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 175 | `o.DrawableUtilsOutlineCompatL.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 176 | `o.HashUtils.asBinder` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 177 | `o.HashUtils.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 178 | `o.ViewUtilsOnApplyWindowInsetsListener.asInterface(o.WindowUtilsApi30Impl, int, int, o.setExpandedLetterSpacing, o.ViewUtilsOnApplyWindowInsetsListener$asBinder):o.MultiViewUpdateListener<android.graphics.Bitmap>` (method) | `classes3.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 179 | `o.MaterialButtonHelper.onTransact.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 180 | `o.MaterialButtonHelper.MediaBrowserCompatItemReceiver` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 181 | `o.MaterialButtonHelper.MediaBrowserCompatMediaItem` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 182 | `o.MaterialButtonHelper.MediaBrowserCompatSearchResultReceiver` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 183 | `o.MaterialButtonHelper.MediaDescriptionCompat` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 184 | `o.NestfputmodelsBeingBuilt.4.f():int` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 185 | `o.NestfputmodelsBeingBuilt.4.f():int` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 186 | `o.NestfputmodelsBeingBuilt.4.e1(int):byte` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 187 | `o.NestfputmodelsBeingBuilt.4.e1(int):byte` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 188 | `o.NestfputmodelsBeingBuilt.4.f():int` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 189 | `o.NestfputmodelsBeingBuilt.4.f():int` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 190 | `o.NestfputmodelsBeingBuilt.4.e1(int):byte` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 191 | `o.NestfputmodelsBeingBuilt.4.e1(int):byte` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 192 | `o.ResultProcessor.RatingCompat` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 193 | `o.ShareDialogCameraEffectHandlercreateAppCall1.onTransact` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 194 | `o.ShareDialogCameraEffectHandlercreateAppCall1.write` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 195 | `o.SwipeDismissBehaviorOnDismissListener.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 196 | `o.SwipeDismissBehaviorOnDismissListener.f` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 197 | `o.TaskCompanionExternalSyntheticLambda0.e1(long):void` (method) | `classes3.dex` | StackOverflow in pass: MarkFinallyVisitor | same node has error | Unknown — obfuscated or unmapped |
| 198 | `o.TaskCompanionExternalSyntheticLambda0.e1(o.TaskCompanionwhenAll1):void` (method) | `classes3.dex` | StackOverflow in pass: MarkFinallyVisitor | same node has error | Unknown — obfuscated or unmapped |
| 199 | `o.SharePhotoBuilder.write` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 200 | `o.Nestfgettimer.5.put(java.lang.Object, java.lang.Object):java.lang.Object` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 201 | `o.Nestfgettimer.5.put(java.lang.Object, java.lang.Object):java.lang.Object` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 202 | `o.Nestfgettimer.5.asInterface():void` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 203 | `o.Nestfgettimer.5.asInterface():void` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 204 | `o.Nestfgettimer.5.put(java.lang.Object, java.lang.Object):java.lang.Object` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 205 | `o.Nestfgettimer.5.put(java.lang.Object, java.lang.Object):java.lang.Object` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 206 | `o.Nestfgettimer.5.asInterface():void` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 207 | `o.Nestfgettimer.5.asInterface():void` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 208 | `o.accesssetProtocolVersionp.e1.3.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes3.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 209 | `o.accesssetProtocolVersionp.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 210 | `o.actualIsOpaque.RemoteActionCompatParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 211 | `o.format.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 212 | `o.format.f` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 213 | `o.getAttestationObject.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 214 | `o.getCloseIconTouchBoundsInt.Keep` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 215 | `o.getCloseIconTouchBoundsInt.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 216 | `o.getPurchaseDedupeParameters.IconCompatParcelizer.Keep` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 217 | `o.getPurchaseDedupeParameters.onTransact` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 218 | `o.getSmallSizeMax.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 219 | `o.isAtLeastP.Keep` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 220 | `o.isAtLeastP.asBinder` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 221 | `o.isChildVisible.AudioAttributesImplApi21Parcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 222 | `o.isChildVisible.MediaBrowserCompatCustomActionResultReceiver` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 223 | `o.isChildVisible.MediaBrowserCompatMediaItem` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 224 | `o.isChildVisible.MediaBrowserCompatSearchResultReceiver` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 225 | `o.isThemeSurfaceColor.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 226 | `o.readMaterialCalendarStyleBoolean.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 227 | `o.setCurrency.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 228 | `o.setDiskRestoreTime.f.2.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 229 | `o.setDiskRestoreTime.f` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 230 | `o.setLines.onInterceptTouchEvent(android.view.MotionEvent):boolean` (method) | `classes3.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 231 | `o.NestfputmodelsBeingBuilt.4.f():int` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 232 | `o.NestfputmodelsBeingBuilt.4.f():int` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 233 | `o.NestfputmodelsBeingBuilt.4.e1(int):byte` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 234 | `o.NestfputmodelsBeingBuilt.4.e1(int):byte` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 235 | `o.NestfputmodelsBeingBuilt.4.f():int` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 236 | `o.NestfputmodelsBeingBuilt.4.f():int` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 237 | `o.NestfputmodelsBeingBuilt.4.e1(int):byte` (method) | `classes3.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 238 | `o.NestfputmodelsBeingBuilt.4.e1(int):byte` (method) | `classes3.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 239 | `o.setSecondaryIconGravity.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 240 | `o.setSecondaryIconGravity.IconCompatParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 241 | `o.setSecondaryIconGravity.Keep` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 242 | `o.setSecondaryIconGravity.RemoteActionCompatParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 243 | `o.setSecondaryIconGravity.asBinder` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 244 | `o.setSecondaryIconGravity.onTransact` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 245 | `o.setSecondaryIconGravity.write` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 246 | `o.setShowMotionSpec.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 247 | `o.setToggleCheckedStateOnClick.AudioAttributesCompatParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 248 | `o.setToggleCheckedStateOnClick.AudioAttributesImplBaseParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 249 | `o.setToggleCheckedStateOnClick.MediaBrowserCompatCustomActionResultReceiver` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 250 | `o.setUserGenerated.IconCompatParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 251 | `o.setUserGenerated.MediaSessionCompatQueueItem` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 252 | `o.setUserGenerated.f` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 253 | `o.zacz.asBinder` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 254 | `o.zacz.e1` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 255 | `o.zacz.onTransact` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 256 | `o.zbj.Keep` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 257 | `o.zbj.asInterface` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 258 | `o.zzp.f` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 259 | `o.zztp.MediaBrowserCompatCustomActionResultReceiver.f` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 260 | `o.zztp.MediaBrowserCompatCustomActionResultReceiver.write` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 261 | `o.zztp.RemoteActionCompatParcelizer` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 262 | `o.zztp.read` (class) | `classes3.dex` | Inner class code generation error | no same-node error logged | High candidate — app/data reference |
| 263 | `o.maybeInitializeEagerComponents.read():void` (method) | `classes4.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 264 | `o.createItemSelectedColorStateList.Keep(o.createColorStateList, o.updateViewPagerScrollState):T` (method) | `classes4.dex` | IF instruction can be used only in fallback mode | same node has error | Unknown — obfuscated or unmapped |
| 265 | `o.getNativeSessionFiles.3.run():void` (method) | `classes4.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 266 | `o.getNativeSessionFiles.3.run():void` (method) | `classes4.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 267 | `o.getTimestampSeconds.5.onAnimationUpdate(android.animation.ValueAnimator):void` (method) | `classes4.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 268 | `o.getTimestampSeconds.5.onAnimationUpdate(android.animation.ValueAnimator):void` (method) | `classes4.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 269 | `o.getTimestampSeconds.1.onAnimationUpdate(android.animation.ValueAnimator):void` (method) | `classes4.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 270 | `o.getTimestampSeconds.1.onAnimationUpdate(android.animation.ValueAnimator):void` (method) | `classes4.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 271 | `o.onSessionChanged.2.afterTextChanged(android.text.Editable):void` (method) | `classes4.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 272 | `o.onSessionChanged.2.afterTextChanged(android.text.Editable):void` (method) | `classes4.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 273 | `o.onSessionChanged.3.onChanged(java.lang.Object):void` (method) | `classes4.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 274 | `o.onSessionChanged.3.onChanged(java.lang.Object):void` (method) | `classes4.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 275 | `o.nativeCoreFile.2.run():void` (method) | `classes4.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 276 | `o.nativeCoreFile.2.run():void` (method) | `classes4.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 277 | `o.nativeCoreFile.3.run():void` (method) | `classes4.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 278 | `o.nativeCoreFile.3.run():void` (method) | `classes4.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 279 | `o.CrashlyticsAppQualitySessionsStoreExternalSyntheticLambda0.2.onClick(android.view.View):void` (method) | `classes4.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 280 | `o.CrashlyticsAppQualitySessionsStoreExternalSyntheticLambda0.2.onClick(android.view.View):void` (method) | `classes4.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 281 | `androidx.core.content.res.FontResourcesParserCompat.parse(org.xmlpull.v1.XmlPullParser, android.content.res.Resources):androidx.core.content.res.FontResourcesParserCompat$FamilyResourceEntry` (method) | `classes.dex` | StackOverflow in pass: RegionMakerVisitor | same node has error | Third party / lower priority |
| 282 | `com.bookfusion.android.reader.utils.NativeWrapper.asBinder(java.lang.String):void` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | High — named app class |
| 283 | `o.AppCompatTextViewSuperCallerApi28.asBinder.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 284 | `o.AndroidConceal.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | High candidate — app/data reference |
| 285 | `o.logEventImplicitlydefault.asInterface.asBinder(o.onPreExecute, long):boolean` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | High candidate — app/data reference |
| 286 | `o.BookCategoriesListConvertertoBookCategoriesListlistType1.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | High candidate — app/data reference |
| 287 | `o.applyDelta.write.2.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 288 | `o.applyDelta.asBinder(o.r8lambdaZmeORH0b9a1FJ17DY04w0WU6DDE, o.configureTab):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 289 | `o.ConstraintsChangedListener.asBinder` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 290 | `o.CustomTabsClient1.e1` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 291 | `o.CustomTabsClient1.write` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 292 | `o.ViewStubCompat.e1.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 293 | `o.Direct.f` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 294 | `o.DialogPresenterExternalSyntheticLambda0.4.run():void` (method) | `classes.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 295 | `o.DialogPresenterExternalSyntheticLambda0.4.run():void` (method) | `classes.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 296 | `o.getErrorClassification.e1(o.getErrorClassification, android.os.Message):void` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 297 | `o.FacebookRequestErrorClassificationWhenMappings.1.run():void` (method) | `classes.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 298 | `o.FacebookRequestErrorClassificationWhenMappings.1.run():void` (method) | `classes.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 299 | `o.r8lambdagYgWcPQGQo_XrMsriloM1WAYo.asInterface(long, java.lang.Object):void` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 300 | `o.setInsets.asBinder(java.lang.Object, o.updateTabViews, o.updateViewPagerScrollState):void` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 301 | `o.GraphRequestExternalSyntheticLambda0.Keep.handleMessage(android.os.Message):boolean` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 302 | `o.ScrollFeedbackProviderCompat.IconCompatParcelizer.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 303 | `o.ScrollFeedbackProviderCompat.f.e1(o.ScrollFeedbackProviderCompat$asBinder):void` (method) | `classes.dex` | StackOverflow in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 304 | `o.ScrollFeedbackProviderCompat.f.f(o.ScrollFeedbackProviderCompat$asBinder):void` (method) | `classes.dex` | StackOverflow in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 305 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.6.asInterface(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 306 | `o.SearchViewAnimationHelperContainedAnimationDelegate1.6.asInterface(java.lang.Object):java.lang.Object` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 307 | `o.areItemsTheSame.e1(o.runPendingAnimations, o.updateLayoutState, boolean, o.updateTabViews, o.configureTab):java.lang.Object` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 308 | `o.ModelManagerWhenMappings.asBinder` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 309 | `o.RemoteServiceWrapperServiceResult.f` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 310 | `o.isAttachedToWindow.asBinder.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 311 | `o.ViewModelStoreProviderStateHolder.Keep.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 312 | `o.ViewSplineRotationXset.Keep(o.r8lambdaZmeORH0b9a1FJ17DY04w0WU6DDE, o.configureTab):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 313 | `o.access1400.IconCompatParcelizer` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 314 | `o.createVariationInstance.f.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 315 | `o.invokeAndReturnWithDefault.Keep.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 316 | `o.onAsyncTypefaceReceived.asInterface.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 317 | `o.applyDelta.write` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 318 | `o.applyRtl.e1` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 319 | `o.assertNotInLayoutOrScroll.f(java.lang.String, o.recycleByLayoutState, int):android.graphics.Typeface` (method) | `classes.dex` | JadxRuntimeException in pass: CodeShrinkVisitor | same node has error | Unknown — obfuscated or unmapped |
| 320 | `o.checkAutoLogAppEventsEnabled.asBinder.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 321 | `o.updateLayoutStateToFillStart.e1(java.lang.String, o.recycleByLayoutState, int):android.graphics.Typeface` (method) | `classes.dex` | JadxRuntimeException in pass: CodeShrinkVisitor | same node has error | Unknown — obfuscated or unmapped |
| 322 | `o.computeGroupBounds.onTransact` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 323 | `o.createResponsesFromObject.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | High candidate — app/data reference |
| 324 | `o.decodeFromPrefs.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | High candidate — app/data reference |
| 325 | `o.enableAutoLogging.f(android.content.res.Resources, android.content.res.XmlResourceParser, android.util.AttributeSet, int):o.updateLastLoggedPurchaseTokens` (method) | `classes.dex` | JadxRuntimeException in pass: CodeShrinkVisitor | same node has error | Unknown — obfuscated or unmapped |
| 326 | `o.computeScroll.f(java.lang.String, int, int):long` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 327 | `o.engineGenerateSeed.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | High candidate — app/data reference |
| 328 | `o.executeAndWaitImpl.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 329 | `o.getAnalyticsExecutor.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 330 | `o.getSafeInsetTop.f(o.getSafeInsetTop$Keep, o.consumeDisplayCutout, boolean, o.updateViewPagerScrollState):o.getSafeInsetTop$Keep<T>` (method) | `classes.dex` | StackOverflow in pass: MarkFinallyVisitor | same node has error | Unknown — obfuscated or unmapped |
| 331 | `o.getCenter.asInterface` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 332 | `o.getDate.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 333 | `o.getDialogFeatureConfig.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 334 | `o.getFirstBaselineToTopHeight.f.e1.invokeSuspend(java.lang.Object):java.lang.Object` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 335 | `o.setSkipScroll.f(int, int, boolean):int` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 336 | `o.getNavigationIcon.asInterface` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 337 | `o.getParams.e1` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 338 | `o.getPushNotificationsRegistrationId.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 339 | `o.getRecipientsfacebook_common_release.f` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 340 | `o.SearchViewAnimationHelperContainedAnimationDelegateExternalSyntheticLambda1.2.e1():java.util.Map<K, java.util.Collection<V>>` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 341 | `o.SearchViewAnimationHelperContainedAnimationDelegateExternalSyntheticLambda1.2.e1():java.util.Map<K, java.util.Collection<V>>` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 342 | `o.SearchViewAnimationHelperContainedAnimationDelegateExternalSyntheticLambda1.asBinder.3.Keep():o.lambdagetDummyTextViewWidthAnimator2comgoogleandroidmaterialsearchSearchViewAnimationHelperContainedAnimationDelegate<K, V>` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 343 | `o.SearchViewAnimationHelperContainedAnimationDelegateExternalSyntheticLambda1.asBinder.3.Keep():o.lambdagetDummyTextViewWidthAnimator2comgoogleandroidmaterialsearchSearchViewAnimationHelperContainedAnimationDelegate<K, V>` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 344 | `o.getSubErrorCode.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 345 | `o.getTappableElementInsets.Keep(o.setBackgroundTintList, java.lang.Object, int, java.lang.Integer):java.util.List<o.initTypeBoundingRectsMaps>` (method) | `classes.dex` | JadxOverflowException in pass: RegionMakerVisitor | same node has error | Unknown — obfuscated or unmapped |
| 346 | `o.GpsTopicsManagerexecutor2.3.e1(java.lang.Object):void` (method) | `classes.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 347 | `o.GpsTopicsManagerexecutor2.3.e1(java.lang.Object):void` (method) | `classes.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 348 | `o.GpsTopicsManagerexecutor2.3.e1(java.lang.Throwable):void` (method) | `classes.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 349 | `o.GpsTopicsManagerexecutor2.3.e1(java.lang.Throwable):void` (method) | `classes.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 350 | `o.getVerticalMargin.Keep` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 351 | `o.initializeLib.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 352 | `o.isUseOnHide.Keep` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 353 | `o.lambdanew0comgoogleandroidmaterialtextfieldEndCompoundLayout.Keep(java.lang.String, java.lang.String):java.lang.String` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 354 | `o.logEventImplicitlydefault.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | High candidate — app/data reference |
| 355 | `o.matchIndicators.f` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 356 | `o.measureNullChild.e1` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 357 | `o.moveToState.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 358 | `o.newMeRequest.e1.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 359 | `o.onActive.asBinder.asInterface.e1` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 360 | `o.onActivityResult.Keep` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 361 | `o.onCompleteWebDialog.asInterface` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 362 | `o.onContextStop.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 363 | `o.onForwardedEvent.asBinder(o.PopupMenu, o.toWindowInsetsControllerCompat$Keep, boolean, o.updateTabViews, int):o.getDividerWidth` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 364 | `o.onForwardedEvent.f(o.PopupMenu, o.toWindowInsetsControllerCompat$Keep, boolean, o.updateTabViews, int):o.getLocationOffset` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 365 | `o.onNavigationEvent.asBinder` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 366 | `o.onViewAdded.asInterface` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 367 | `o.performConfigurationChanged.asBinder.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 368 | `o.performExpand.f(o.setPromptPosition, java.lang.Object, o.setOnItemSelectedListener, boolean, o.updateTabViews, o.configureTab, int):java.lang.Object` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 369 | `o.putExpiredPermissions.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | High candidate — app/data reference |
| 370 | `o.startHideAnimationTranslate.3.Keep(o.startHideAnimationTranslate, java.lang.CharSequence):java.util.Iterator` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 371 | `o.startHideAnimationTranslate.3.Keep(o.startHideAnimationTranslate, java.lang.CharSequence):java.util.Iterator` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 372 | `o.startHideAnimationTranslate.3.Keep(o.startHideAnimationTranslate, java.lang.CharSequence):java.util.Iterator` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 373 | `o.startHideAnimationTranslate.3.Keep(o.startHideAnimationTranslate, java.lang.CharSequence):java.util.Iterator` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 374 | `o.reason.asInterface` (class) | `classes2.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 375 | `o.reportFullyDrawn.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 376 | `o.setFacebookDomain.asBinder(long, boolean):boolean` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | High candidate — app/data reference |
| 377 | `o.setFacebookDomain.asInterface(int):boolean` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | High candidate — app/data reference |
| 378 | `o.setFacebookDomain.f(long, int, int, int, o.LegacyTokenHelper$asInterface):void` (method) | `classes.dex` | IndexOutOfBoundsException in pass: RegionMakerVisitor | same node has error | High candidate — app/data reference |
| 379 | `o.SearchViewAnimationHelperContainedAnimationDelegateExternalSyntheticLambda1.5.e1():java.util.Map<K, java.util.Collection<V>>` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 380 | `o.SearchViewAnimationHelperContainedAnimationDelegateExternalSyntheticLambda1.5.e1():java.util.Map<K, java.util.Collection<V>>` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 381 | `o.SearchViewAnimationHelperContainedAnimationDelegateExternalSyntheticLambda1.asBinder.3.Keep():o.lambdagetDummyTextViewWidthAnimator2comgoogleandroidmaterialsearchSearchViewAnimationHelperContainedAnimationDelegate<K, V>` (method) | `classes2.dex` | Method generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 382 | `o.SearchViewAnimationHelperContainedAnimationDelegateExternalSyntheticLambda1.asBinder.3.Keep():o.lambdagetDummyTextViewWidthAnimator2comgoogleandroidmaterialsearchSearchViewAnimationHelperContainedAnimationDelegate<K, V>` (method) | `classes2.dex` | Method generation error: arguments unloaded | no same-node error logged | Unknown — obfuscated or unmapped |
| 383 | `o.setContentInsetsRelative.Keep` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 384 | `o.setParentCompositionContext.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 385 | `o.setQueryRefinementEnabled.e1` (class) | `classes.dex` | Inner class code generation error | no same-node error logged | Unknown — obfuscated or unmapped |
| 386 | `o.setUserData.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | Unknown — obfuscated or unmapped |
| 387 | `o.setUserIDlambda1.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | High candidate — app/data reference |
| 388 | `o.writeSettingToCache.<clinit>():void` (method) | `classes.dex` | Method code generation error | same node has error | High candidate — app/data reference |

Target signatures and duplicate events are listed above; stack traces remain in the local verbose log under `.cache/`. The identifiers are not proprietary source. Additional warning-only methods, unlogged decompiler inaccuracies and failed class-save errors are not included. Alternative output presence is not proof of faithful semantics; inspect critical DEX instructions and control flow.
