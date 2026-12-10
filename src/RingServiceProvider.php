<?php

namespace Techenby\Ring;

use Illuminate\Support\ServiceProvider;
use Native\Mobile\Testing\FakeBridge;
use Techenby\Ring\Testing\RingMacros;

class RingServiceProvider extends ServiceProvider
{
    public function register(): void
    {
        $this->app->singleton(Ring::class);

        if ($this->app->runningUnitTests()
            && class_exists(FakeBridge::class)
            && method_exists(FakeBridge::class, 'macro')) {
            RingMacros::register();
        }
    }
}
