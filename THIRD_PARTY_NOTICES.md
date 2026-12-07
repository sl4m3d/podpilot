# Third-party notices

## GreenPods protocol research

PodPilot's AAP packet layout, control identifiers and Bluetooth transport approach were informed by the public protocol research in **GreenPods** by Andrew Komkov:

- Repository: https://github.com/andrewkomkov/GreenPods
- License: MIT
- The original GreenPods source code is not bundled as a dependency in this project. PodPilot contains its own focused implementation of the protocol framing and controls required for v1.0.

The upstream MIT license notice is reproduced below as an attribution for the protocol research and implementation ideas used in this project.

```text
MIT License

Copyright (c) 2026 Andrew Komkov

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## CAPod model registry reference

AirPods 5 model identification (`0x3620`) was checked against the public CAPod model registry:

- Repository: https://github.com/d4rken-org/capod
- No CAPod implementation source code is bundled in PodPilot.

## Runtime dependency

`org.lsposed.hiddenapibypass:hiddenapibypass:6.1` is an external Maven dependency, used only to attempt narrow reflective access to the Android Bluetooth socket constructor needed for the AAP L2CAP channel. It is not copied into this repository.
