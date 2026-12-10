<?php

namespace Techenby\Alarms;

use Illuminate\Support\ServiceProvider;
use Native\Mobile\Testing\FakeBridge;
use Techenby\Alarms\Testing\AlarmsMacros;

class AlarmsServiceProvider extends ServiceProvider
{
    public function register(): void
    {
        $this->app->singleton(Alarms::class);

        if ($this->app->runningUnitTests()
            && class_exists(FakeBridge::class)
            && method_exists(FakeBridge::class, 'macro')) {
            AlarmsMacros::register();
        }
    }
}
