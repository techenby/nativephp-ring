<?php

namespace Techenby\Alarms\Events;

use Illuminate\Foundation\Events\Dispatchable;

class PermissionChanged
{
    use Dispatchable;

    public function __construct(
        public string $authorization,
    ) {}
}
