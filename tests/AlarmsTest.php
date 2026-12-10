<?php

use Carbon\CarbonImmutable;
use Native\Mobile\Testing\Native;
use Techenby\Alarms\Authorization;
use Techenby\Alarms\Facades\Alarms;

beforeEach(function () {
    $this->bridge = Native::fakeBridge();
    CarbonImmutable::setTestNow('2026-12-10 12:00:00');
});

afterEach(function () {
    CarbonImmutable::setTestNow();
});

it('schedules a timer to ring the given number of seconds from now', function () {
    $this->bridge->allowAlarms();

    $scheduled = Alarms::timer('pasta', 600)->title('Pasta is ready')->schedule();

    expect($scheduled)->toBeTrue();
    $this->bridge->assertAlarmScheduled(fn (array $alarm) => $alarm === [
        'id' => 'pasta',
        'firesAt' => CarbonImmutable::parse('2026-12-10 12:10:00')->getTimestamp(),
        'title' => 'Pasta is ready',
        'stopLabel' => 'Stop',
        'repeatLabel' => null,
        'repeatSeconds' => null,
        'url' => null,
        'tint' => null,
    ]);
});

it('schedules an alarm at a date and time', function () {
    $this->bridge->allowAlarms();

    Alarms::at('wake', CarbonImmutable::parse('2026-12-11 07:00:00'))->schedule();

    $this->bridge->assertAlarmScheduled(
        fn (array $alarm) => $alarm['firesAt'] === CarbonImmutable::parse('2026-12-11 07:00:00')->getTimestamp()
    );
});

it('sends the buttons, url and tint', function () {
    $this->bridge->allowAlarms();

    Alarms::timer('step-2', 300)
        ->title('Step 2 timer')
        ->stopButton('Done')
        ->repeatButton('+1 min', 60)
        ->opens('/recipes/12/cook')
        ->tint('cc3f2f')
        ->schedule();

    $this->bridge->assertAlarmScheduled(fn (array $alarm) => $alarm['stopLabel'] === 'Done'
        && $alarm['repeatLabel'] === '+1 min'
        && $alarm['repeatSeconds'] === 60
        && $alarm['url'] === '/recipes/12/cook'
        && $alarm['tint'] === '#CC3F2F');
});

it('titles an alarm with the app name by default', function () {
    $this->bridge->allowAlarms();

    Alarms::timer('pasta', 60)->schedule();

    $this->bridge->assertAlarmScheduled(fn (array $alarm) => $alarm['title'] === 'Test App');
});

it('returns false when the device will not ring the alarm', function () {
    $this->bridge->allowAlarms(false);

    expect(Alarms::timer('pasta', 60)->schedule())->toBeFalse();
});

it('returns false when the native side reports an error', function () {
    $this->bridge->respondTo('Alarms.Schedule', ['status' => 'error', 'code' => 'INVALID_PARAMETERS', 'message' => 'id is required']);

    expect(Alarms::timer('pasta', 60)->schedule())->toBeFalse();
});

it('returns false without calling the bridge when the plugin is not in the app build', function () {
    $this->bridge->withoutCapability('Alarms.Schedule');

    expect(Alarms::timer('pasta', 60)->schedule())->toBeFalse();
    $this->bridge->assertNoAlarmsScheduled();
});

it('rejects a timer shorter than a second', function () {
    Alarms::timer('pasta', 0);
})->throws(InvalidArgumentException::class);

it('rejects a repeat shorter than a second', function () {
    Alarms::timer('pasta', 60)->repeatButton('Again', 0);
})->throws(InvalidArgumentException::class);

it('rejects a tint that is not a hex colour', function () {
    Alarms::timer('pasta', 60)->tint('red');
})->throws(InvalidArgumentException::class);

it('reports whether alarms can ring', function () {
    $this->bridge->respondTo('Alarms.Status', [
        'supported' => true,
        'authorization' => 'notDetermined',
        'exact' => false,
        'fullScreen' => true,
    ]);

    $status = Alarms::status();

    expect($status->supported)->toBeTrue()
        ->and($status->authorization)->toBe(Authorization::NotDetermined)
        ->and($status->exact)->toBeFalse()
        ->and($status->canRing())->toBeTrue();
});

it('reports alarms as unsupported when the plugin is not in the app build', function () {
    $this->bridge->withoutCapability('Alarms.Status');

    $status = Alarms::status();

    expect($status->supported)->toBeFalse()
        ->and($status->canRing())->toBeFalse();
});

it('cannot ring when the user denied alarms', function () {
    $this->bridge->allowAlarms(false);

    expect(Alarms::status()->canRing())->toBeFalse();
});

it('lists the scheduled alarms', function () {
    $this->bridge->withScheduledAlarms([
        ['id' => 'pasta', 'title' => 'Pasta is ready', 'firesAt' => 1765368600, 'ringing' => true, 'url' => '/cook'],
    ]);

    $alarms = Alarms::scheduled();

    expect($alarms)->toHaveCount(1)
        ->and($alarms[0]->id)->toBe('pasta')
        ->and($alarms[0]->title)->toBe('Pasta is ready')
        ->and($alarms[0]->firesAt->getTimestamp())->toBe(1765368600)
        ->and($alarms[0]->ringing)->toBeTrue()
        ->and($alarms[0]->url)->toBe('/cook');
});

it('cancels an alarm by id', function () {
    Alarms::cancel('pasta');

    $this->bridge->assertAlarmCancelled('pasta');
});

it('cancels every alarm', function () {
    Alarms::cancelAll();

    $this->bridge->assertAlarmCancelled();
});

it('asks the user to allow alarms', function () {
    Alarms::requestPermission();

    $this->bridge->assertCalled('Alarms.RequestPermission');
});
