# Arrow plug-in for IntelliJ-based IDEs

Different helpers related to [Arrow](https://arrow-kt.io/) libraries.

<a href="https://plugins.jetbrains.com/plugin/24550-arrow"><img height="48px" src="media/marketplace.png" /></a>


## Inspections and hints

This is a list of provided inspections and hints.
When possible, the plug-in also offers a fix for the problem.

_Related to `Raise`_:

- References to the `Raise` context for an operation, when potentially ambiguous
- Missing `bind` and `bindAll`
- Different contexts, and missing `withError`
- Idiomatic usage of `ensure` and `ensureNotNull`
- Potential escape of `Raise` context
- Gutter icons for calls using `Raise`

_Related to `Eval`_:
- Matching on `Eval` values directly
- Gutter icons for `later` and `always`

_Related to non-empty collections_:

- Redundant operations or checks, like `isEmpty` or `firstOrNull`

_Related to atomics_:

- Incorrect usage of `Atomic` with primitive types

_Related to serialization_:

- Missing serializer for an Arrow type

![Video of bind](media/bind.gif)

## Debugger

The plug-in provides custom renderers for the JVM debugger for the main types in `arrow-core`:

- `Either`, `Ior`, and `Option` show the variant and the wrapped values, like `Left(1)` or `Both("a", Some(2))`;
- `NonEmptyList` and `NonEmptySet` are shown as their underlying collection.

Those renderers can be disabled in _Settings_ → _Build, Execution, Deployment_ → _Debugger_ → _Data Views_ → _Java Type Renderers_.

## Running the development version

Open the project in IntelliJ, or run `./gradlew runIde` from the command line.

On the first run, an entire IntelliJ IDEA is downloaded, so it can take quite some time.

## License

    Copyright (C) 2024 The Arrow Authors

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.