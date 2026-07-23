# Close Command

client-side fabric mod that adds `/close`. set a timer and minecraft closes itself when it runs out. good for falling asleep with the game open.

made for minecraft 1.21.11.

## usage

```
/close <time> [safe]
/close status
/close cancel
```

only one timer runs at a time. running `/close` again just replaces it and tells you what was left. `status` shows the time remaining, `cancel` calls it off.

## time formats

it's loose about how you type the time. numbers get added up, and you can drop `safe` anywhere.

| you type | you get |
| --- | --- |
| `/close 5 minutes` | 5 minutes |
| `/close 3 minutes 12 seconds` | 3m 12s |
| `/close 3:12 minutes` | 3m 12s (a colon steps down a unit) |
| `/close 1:30:00 hours` | 1h 30m 0s |
| `/close 5h` | 5 hours |
| `/close 3.141 seconds` | decimals are fine |
| `/close 90s safe` | 90s, saves first |
| `/close 2 years` | sure |

a bare number with no unit counts as seconds.

units: `ms`, `s`, `m`/`min`, `h`, `d`, `w`, `mo` (30 days), `y` (365 days), plus the long forms. tab-complete fills them in for you.

## safe vs not

- default: hard kill. closes right away, nothing saved.
- `safe`: closes cleanly so single-player worlds save first.

## install

grab the jar from [releases](https://github.com/Avalenced/Close-Command/releases) and drop it in your `mods/` folder next to [fabric api](https://modrinth.com/mod/fabric-api).

## build

needs jdk 21. the wrapper pulls everything else.

```
gradlew.bat build     # windows
./gradlew build       # mac/linux
```

jar lands in `build/libs/`.
