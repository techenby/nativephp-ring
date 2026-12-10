<?php

namespace Techenby\Alarms;

enum Authorization: string
{
    case Authorized = 'authorized';
    case Denied = 'denied';
    case NotDetermined = 'notDetermined';
}
