# Tripper Pod: song titles and custom graphics

## Finding

No verified software-only method was found for arbitrary text, uploaded images, or custom animation frames on the stock Royal Enfield Tripper navigation pod (`RE_DISP`). This is a finding about the known interface, not proof that all firmware commands have been discovered. The full Tripper Dash TFT is a different device.

## Evidence

1. [WazeTripper protocol notes](https://github.com/jnsdias/wazetripper/blob/main/docs/PROTOCOL.md) describe fixed 20-byte messages. The known navigation message selects resident icon IDs, numeric distance fields, day/night or intensity values, and bottom-line information. The known command set has no documented text string, drawing primitive, pixel-addressing or image-transfer command. The document explicitly lists untested icon ranges and unresolved fields, so it is not an exhaustive firmware specification.
2. [WazeTripper packet implementation](https://github.com/jnsdias/wazetripper/blob/main/src/com/waze/wazetripper/TripperProtocol.java) implements navigation, compass, time, pairing, loading and a call-icon command. No text or custom image encoder was found in that file. This supports the limits of this implementation; it cannot establish the absence of undocumented firmware features.
3. [Motolog's developer discussion](https://www.reddit.com/r/RoyalEnfieldHunter350/comments/1uxy7jy/its_live_the_royal_enfield_tripper_companion_app/) directly addresses requests for music indication, song/caller names and additional layouts. The developer reports that the pod's firmware controls the display and cannot stream custom images/instructions like the TFT Dash. This is independent developer experience, not an official hardware specification.
4. A [custom compass/navigation project](https://www.reddit.com/r/royalenfield/comments/1qwuat1/replaced_trippernav_with_my_own_custom_compass/) uses its own screen, embedded controller, sensors and firmware. It is a replacement device, not evidence that custom graphics work on the original pod.

## Feasible distinctions

| Idea | Evidence / limitation |
| --- | --- |
| Song title and artist on the stock pod | No verified command found. Reading media metadata on Android does not solve rendering it on the pod. |
| Album artwork or custom animated characters | No verified graphics-transfer interface found. |
| Cycling built-in symbols | The known icon selector makes limited frame-like sequences plausible, but smoothness, update rate and visual behavior need a parked hardware test. This is not arbitrary animation. |
| Call indication | A specific call-overlay command is documented, but confirmation varies between the README and protocol notes. Verify on the actual unit. Caller text is not established. |
| Undocumented display commands | Possible research lead, not evidence of support. Unknown icon IDs may simply select more resident symbols. |
| Firmware changes | Would require a separate hardware/firmware investigation. No verified custom-firmware route was found in the inspected sources. Do not treat this as a ready installation path. |
| Replacement round display/controller | Gives control over fonts and graphics in a newly built device. Mechanical fit, waterproofing, power supply and daylight visibility become hardware work. Reusing the original LCD is not established. |

## Next evidence needed

A non-destructive inspection of the actual pod's advertised GATT services, hardware/firmware identifiers if exposed, and Bluetooth traffic from ordinary owner-initiated navigation sessions could establish whether this unit exposes anything beyond the documented UART-style interface. Capture files can contain pairing and location data and should remain local. No hardware probe, live capture, unknown command, firmware write or pod modification was performed in this research.

The Android prototype remains unchanged. Do not advertise song names, caller names, weather text or arbitrary animations as supported features.
