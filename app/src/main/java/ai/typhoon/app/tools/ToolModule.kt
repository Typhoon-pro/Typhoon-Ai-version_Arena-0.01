package ai.typhoon.app.tools

import ai.typhoon.app.plugin.TyphoonTool
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * Registers every built-in tool into [ai.typhoon.app.plugin.ToolManager].
 *
 * Adding a capability = writing one class + one line here. External plugins use
 * the same mechanism through the `plugin` package, so the core never grows a
 * switch statement.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ToolModule {

    @Binds @IntoSet abstract fun calculator(tool: CalculatorTool): TyphoonTool
    @Binds @IntoSet abstract fun conversion(tool: ConversionTool): TyphoonTool
    @Binds @IntoSet abstract fun deviceTime(tool: DeviceTimeTool): TyphoonTool
    @Binds @IntoSet abstract fun alarm(tool: AlarmTool): TyphoonTool
    @Binds @IntoSet abstract fun timer(tool: TimerTool): TyphoonTool
    @Binds @IntoSet abstract fun reminder(tool: ReminderTool): TyphoonTool
    @Binds @IntoSet abstract fun note(tool: NoteTool): TyphoonTool
    @Binds @IntoSet abstract fun memory(tool: MemoryTool): TyphoonTool
    @Binds @IntoSet abstract fun deviceStatus(tool: DeviceStatusTool): TyphoonTool
    @Binds @IntoSet abstract fun appLauncher(tool: AppLauncherTool): TyphoonTool
    @Binds @IntoSet abstract fun web(tool: WebTool): TyphoonTool
    @Binds @IntoSet abstract fun weather(tool: WeatherTool): TyphoonTool
    @Binds @IntoSet abstract fun news(tool: NewsTool): TyphoonTool
    @Binds @IntoSet abstract fun maps(tool: MapsTool): TyphoonTool
    @Binds @IntoSet abstract fun media(tool: MediaControlTool): TyphoonTool
    @Binds @IntoSet abstract fun files(tool: FileTool): TyphoonTool
    @Binds @IntoSet abstract fun contacts(tool: ContactsTool): TyphoonTool
    @Binds @IntoSet abstract fun call(tool: CallTool): TyphoonTool
    @Binds @IntoSet abstract fun sms(tool: SmsTool): TyphoonTool
    @Binds @IntoSet abstract fun calendar(tool: CalendarTool): TyphoonTool
    @Binds @IntoSet abstract fun notifications(tool: NotificationSummaryTool): TyphoonTool
    @Binds @IntoSet abstract fun smartHome(tool: SmartHomeTool): TyphoonTool
    @Binds @IntoSet abstract fun summarise(tool: SummariseTool): TyphoonTool
    @Binds @IntoSet abstract fun translate(tool: TranslateTool): TyphoonTool
    @Binds @IntoSet abstract fun document(tool: DocumentTool): TyphoonTool
}
