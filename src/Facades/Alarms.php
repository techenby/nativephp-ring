<?php

namespace Techenby\Alarms\Facades;

use DateTimeInterface;
use Illuminate\Support\Facades\Facade;
use Techenby\Alarms\AlarmStatus;
use Techenby\Alarms\PendingAlarm;
use Techenby\Alarms\ScheduledAlarm;

/**
 * @method static PendingAlarm timer(string $id, int $seconds)
 * @method static PendingAlarm at(string $id, DateTimeInterface $time)
 * @method static AlarmStatus status()
 * @method static void requestPermission()
 * @method static void cancel(string $id)
 * @method static void cancelAll()
 * @method static list<ScheduledAlarm> scheduled()
 *
 * @see \Techenby\Alarms\Alarms
 */
class Alarms extends Facade
{
    protected static function getFacadeAccessor(): string
    {
        return \Techenby\Alarms\Alarms::class;
    }
}
