<?php

namespace Techenby\Ring\Facades;

use DateTimeInterface;
use Illuminate\Support\Facades\Facade;
use Techenby\Ring\AlarmStatus;
use Techenby\Ring\PendingAlarm;
use Techenby\Ring\ScheduledAlarm;

/**
 * @method static PendingAlarm timer(string $id, int $seconds)
 * @method static PendingAlarm at(string $id, DateTimeInterface $time)
 * @method static AlarmStatus status()
 * @method static void requestPermission()
 * @method static void cancel(string $id)
 * @method static void cancelAll()
 * @method static list<ScheduledAlarm> scheduled()
 *
 * @see \Techenby\Ring\Ring
 */
class Ring extends Facade
{
    protected static function getFacadeAccessor(): string
    {
        return \Techenby\Ring\Ring::class;
    }
}
