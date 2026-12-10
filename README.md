# Alarms for NativePHP Mobile

Alarms and timers that ring like the Clock app's: full screen, through the silent switch and Focus, until the user stops them.

- **iOS 26 and later:** Apple's [AlarmKit](https://developer.apple.com/documentation/alarmkit).
- **Android:** an exact alarm that opens a ringing screen over the lock screen and loops the alarm sound until stopped.

A notification plays its sound once, and silent mode mutes it. Use this when missing it matters: cooking timers, wake-up alarms, medication reminders.

## Installation

```bash
composer require techenby/nativephp-alarms
php artisan vendor:publish --tag=nativephp-plugins-provider
php artisan native:plugin:register techenby/nativephp-alarms
php artisan native:plugin:list
```

Then rebuild the app with `php artisan native:run`.

## Usage

```php
use Techenby\Alarms\Facades\Alarms;

// Ring in 10 minutes.
Alarms::timer('pasta', 600)
    ->title('Pasta is ready')
    ->schedule();

// Ring at a date and time.
Alarms::at('wake-up', now()->addDay()->setTime(7, 0))
    ->title('Wake up')
    ->repeatButton('Snooze', 9 * 60)
    ->schedule();
```

`schedule()` returns `false` when the device can't ring the alarm: iOS before 26, alarms not allowed, or the app running outside a device. Use that to fall back to a notification:

```php
$ringing = Alarms::timer("step-{$step}", $seconds)
    ->title("Step {$step} timer")
    ->repeatButton('+1 min', 60)
    ->opens("/recipes/{$recipe->id}/cook")
    ->tint('#CC3F2F')
    ->schedule();

if (! $ringing) {
    // Send a local notification instead.
}
```

Scheduling an alarm with an id that's already scheduled replaces it.

### Options

| Method | What it does |
| --- | --- |
| `title(string $title)` | The alarm's title. Defaults to the app name. |
| `stopButton(string $label)` | The Stop button's label. Defaults to "Stop". iOS 26.1 and later draws its own Stop button and ignores this. |
| `repeatButton(string $label, int $seconds)` | A second button that stops the alarm and rings it again after `$seconds`, like "+1 min" or "Snooze". |
| `opens(string $url)` | Opens the app at this path when the alarm is stopped. |
| `tint(string $hex)` | The accent colour, as a six-digit hex string. |

### Other methods

```php
Alarms::cancel('pasta');      // Cancels it, or silences it if it's ringing.
Alarms::cancelAll();          // Cancels every alarm this app scheduled.
Alarms::scheduled();          // list<ScheduledAlarm>: id, title, firesAt, ringing, url.
Alarms::status();             // AlarmStatus: supported, authorization, exact, fullScreen, canRing().
Alarms::requestPermission();  // Asks the user; the answer arrives as PermissionChanged.
```

On iOS, the first `schedule()` asks the user if they haven't answered yet. On Android, `schedule()` returns `false` until notifications are allowed, because the ringing screen and its Stop button live in a notification. Call `requestPermission()` first, at a moment that makes sense in your app.

### Events

Events reach PHP only while the app is running, and only screens that are open hear them. A stopped alarm still opens its URL when the app isn't running, but when the alarm opens a URL, the screen that was listening for `AlarmStopped` may already be gone. Use the URL itself as the signal in that case.

| Event | Payload | When |
| --- | --- | --- |
| `Techenby\Alarms\Events\AlarmStopped` | `id`, `url` | The user stopped a ringing alarm. |
| `Techenby\Alarms\Events\AlarmRepeated` | `id`, `firesAt` (Unix seconds) | The user pressed the repeat button. |
| `Techenby\Alarms\Events\PermissionChanged` | `authorization`: `authorized`, `denied` or `notDetermined` | After `requestPermission()`, or the prompt the first `schedule()` shows. |

```php
use Native\Mobile\Attributes\OnNative;
use Techenby\Alarms\Events\AlarmStopped;

#[OnNative(AlarmStopped::class)]
public function alarmStopped(string $id, ?string $url = null): void
{
    //
}
```

### JavaScript

```js
import { Alarms, Events } from '@techenby/nativephp-alarms';
import { on } from '@nativephp/native';

await Alarms.timer('pasta', 600, { title: 'Pasta is ready', repeatLabel: '+1 min', repeatSeconds: 60 });
on(Events.AlarmStopped, ({ id }) => console.log(`${id} stopped`));
```

## iOS

- Needs iOS 26 or later and Xcode 26 or later. On older iOS, `status()->supported` is `false` and `schedule()` returns `false`. AlarmKit is weakly linked, so older phones still launch.
- iOS asks once whether the app may schedule alarms. The plugin sets a generic reason in `NSAlarmKitUsageDescription`. Set your own in `config/nativephp.php`:

  ```php
  'permissions' => [
      'NSAlarmKitUsageDescription' => 'Cook timers ring when they finish, even on silent.',
  ],
  ```

- Alarms show the alert only. AlarmKit's lock-screen countdown needs a widget extension, which this plugin doesn't add.

## Android

The plugin adds these permissions:

| Permission | Why |
| --- | --- |
| `SCHEDULE_EXACT_ALARM` | To ring on the second. Android 14+ turns it off for new installs. `requestPermission()` opens the setting, and `status()->exact` tells you whether it's on. When it's off, alarms still ring but may be a few minutes late. |
| `POST_NOTIFICATIONS` | To show the ringing screen and its buttons. `requestPermission()` asks for it. |
| `USE_FULL_SCREEN_INTENT` | To open the ringing screen over the lock screen. On Android 14+ Google Play only grants it to alarm and calling apps (`status()->fullScreen`). Without it the alarm still rings, as a heads-up notification with Stop and repeat buttons. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | To keep the alarm sound playing until it's stopped. Declare this foreground service in the Play Console. |
| `RECEIVE_BOOT_COMPLETED` | To schedule alarms again after a restart. |
| `WAKE_LOCK`, `VIBRATE` | To ring and vibrate with the screen off. |

An alarm stops by itself after ringing for 10 minutes, like the Clock app.

## Testing your app

Under a test runner, the plugin adds helpers to NativePHP's `FakeBridge`:

```php
use Native\Mobile\Testing\Native;

Native::fakeBridge()->allowAlarms();          // status() can ring, schedule() returns true
Native::fakeBridge()->allowAlarms(false);     // the user said no
Native::fakeBridge()->withScheduledAlarms([['id' => 'pasta', 'title' => 'Pasta', 'firesAt' => 1765368600]]);

Native::test(TimerScreen::class)
    ->tap('Start')
    ->assertAlarmScheduled(fn (array $alarm) => $alarm['id'] === 'pasta' && $alarm['repeatSeconds'] === 60)
    ->assertAlarmCancelled('pasta')
    ->assertNoAlarmsScheduled();
```

## License

MIT
