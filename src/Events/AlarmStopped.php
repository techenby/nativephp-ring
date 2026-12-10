<?php

namespace Techenby\Ring\Events;

use Illuminate\Foundation\Events\Dispatchable;

class AlarmStopped
{
    use Dispatchable;

    public function __construct(
        public string $id,
        public ?string $url = null,
    ) {}
}
