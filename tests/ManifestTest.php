<?php

function manifest(): array
{
    return json_decode(file_get_contents(dirname(__DIR__).'/nativephp.json'), true, flags: JSON_THROW_ON_ERROR);
}

function nativeSource(string $platform): string
{
    $extension = $platform === 'ios' ? 'swift' : 'kt';

    return implode("\n", array_map('file_get_contents', glob(dirname(__DIR__)."/resources/{$platform}/*.{$extension}")));
}

it('points every bridge function at a class in the native code', function (string $platform) {
    $source = nativeSource($platform);

    foreach (manifest()['bridge_functions'] as $function) {
        $class = last(explode('.', $function[$platform]));

        expect($source)->toContain("class {$class}");
    }
})->with(['ios', 'android']);

it('registers every Android component it declares', function () {
    $android = manifest()['android'];
    $source = nativeSource('android');

    $components = [...$android['activities'], ...$android['services'], ...$android['receivers']];

    foreach ($components as $component) {
        expect($source)->toContain('class '.last(explode('.', $component['name'])));
    }
});

it('declares events that exist and that the native code sends', function () {
    foreach (manifest()['events'] as $event) {
        expect(class_exists($event))->toBeTrue();

        $escaped = str_replace('\\', '\\\\', $event);

        expect(nativeSource('ios'))->toContain($escaped)
            ->and(nativeSource('android'))->toContain($escaped);
    }
});

it('explains why it asks to schedule alarms on iOS', function () {
    expect(manifest()['ios']['info_plist'])->toHaveKey('NSAlarmKitUsageDescription');
});
