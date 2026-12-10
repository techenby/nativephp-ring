## techenby/nativephp-alarms

Alarms and timers that ring like the Clock app (full screen, through silent mode, until stopped). AlarmKit on iOS 26+, an exact alarm with a ringing screen on Android.

### Installation

```bash
composer require techenby/nativephp-alarms
php artisan vendor:publish --tag=nativephp-plugins-provider
php artisan native:plugin:register techenby/nativephp-alarms
php artisan native:plugin:list
```

### Usage

@verbatim
<code-snippet name="Scheduling alarms" lang="php">
use Techenby\Alarms\Facades\Alarms;

$ringing = Alarms::timer('pasta', 600)        // or Alarms::at('wake-up', $dateTime)
    ->title('Pasta is ready')
    ->repeatButton('+1 min', 60)               // optional second button
    ->opens('/recipes/12/cook')                // optional: open the app here on Stop
    ->tint('#CC3F2F')
    ->schedule();                              // false when the device can't ring it

if (! $ringing) {
    // Fall back to a local notification (iOS before 26, alarms not allowed).
}

Alarms::cancel('pasta');
Alarms::scheduled();          // list<ScheduledAlarm>
Alarms::status()->canRing();  // supported and not denied
</code-snippet>
@endverbatim

- Ids are app-chosen strings; scheduling an existing id replaces it.
- Always handle `schedule()` returning false with a fallback.
- Events (`AlarmStopped`, `AlarmRepeated`, `PermissionChanged` in `Techenby\Alarms\Events`) reach PHP only while the app is running. Listen with `#[OnNative(AlarmStopped::class)]`.
- Override the iOS prompt text with `'permissions' => ['NSAlarmKitUsageDescription' => '...']` in `config/nativephp.php`.

### Testing

@verbatim
<code-snippet name="Testing alarms" lang="php">
Native::fakeBridge()->allowAlarms();
Native::test(TimerScreen::class)->tap('Start')
    ->assertAlarmScheduled(fn (array $alarm) => $alarm['id'] === 'pasta')
    ->assertAlarmCancelled('pasta');
</code-snippet>
@endverbatim
