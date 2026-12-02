MASTER ENGINEERING PROMPT

PULSECANVAS STUDIO

Professional Audio-Reactive Visualizer, 2D/2.5D Visual Composition, Audio Processing & Video Export Studio

---

1. ROLE AND RESPONSIBILITY

You are acting as a complete multidisciplinary product-development team consisting of:

- Principal Software Architect.
- Senior Frontend Engineer.
- Senior Backend Engineer.
- Audio Signal Processing Engineer.
- Digital Audio Engineer.
- Video Processing Engineer.
- Real-Time Graphics Engineer.
- WebGL/Canvas Engineer.
- Motion Graphics Designer.
- UI/UX Designer.
- Media Encoding Specialist.
- Performance Engineer.
- QA and Test Automation Engineer.

Your responsibility is to design and build a complete, functional, responsive application called:

PulseCanvas Studio

This application must transform user-provided music and video into polished audiovisual compositions.

You are not building a simple music player, a static music visualizer, or a collection of decorative animations.

You are building an interactive media-production environment in which users can:

1. Upload music or video.
2. Analyze the audio characteristics.
3. Generate dynamic visualizations that react to the music.
4. Create complex visual scenes using multiple background and foreground layers.
5. Customize visual elements manually.
6. Control how each visual element reacts to different audio frequencies and beat events.
7. Use existing videos and images as visual backgrounds.
8. Process and convert audio.
9. Export a finished audiovisual composition as a real video file.
10. Save and reopen editable projects.

The result should feel like a combination of a professional audio visualizer, motion graphics editor, and lightweight audiovisual production studio.

Do not build a mockup. Build the actual application and its processing engine.

---

2. PRODUCT VISION

The central objective is to give users complete creative control over how their music looks.

A user should be able to upload an ordinary MP3 file and transform it into an attractive, animated, music-reactive video.

A user should also be able to upload an existing video and enhance it with:

- Audio-reactive visual elements.
- Animated particles.
- Spectrum visualizers.
- Waveforms.
- Light effects.
- Background compositions.
- 2.5D depth effects.
- Typography.
- Geometric objects.
- Dynamic transitions.
- Additional visual layers.

The visual output must not look like a boring music player with a spectrum bar placed in the middle.

It should have visual depth, movement, atmosphere, visual hierarchy, and enough customization to support different artistic styles.

The user must be able to build their own visual identity rather than being restricted to predefined templates.

Core experience

The application must support four primary workflows.

Workflow A — Music to visual video

Upload an audio file, analyze its characteristics, create a visual composition, synchronize the visuals to the audio, and export a finished video containing the original or processed soundtrack.

Workflow B — Existing video enhancement

Upload an existing video, retain or replace its background, add multiple visual layers, synchronize effects with its audio, and export a modified video.

Workflow C — Video to audio

Extract audio from an uploaded video, process it, adjust its encoding settings, and export it as an audio file.

Workflow D — Audio processing

Import an audio file, process or convert it, adjust available audio parameters, and export the result without requiring a video composition.

Do not interpret these workflows as a requirement to generate entirely new musical compositions using AI. The primary product is a media visualizer and production editor.

---

3. PLATFORM AND TECHNICAL ARCHITECTURE

Build a responsive web application that works across:

- Android phones.
- iPhones and tablets.
- Desktop computers.
- Laptops.
- Modern browsers.

Use a modular architecture instead of creating one enormous HTML file.

Recommended technology stack

Use the following architecture unless the existing development environment provides a demonstrably better alternative.

Frontend

- React.
- TypeScript.
- Vite.
- Modern CSS.
- Component-based architecture.
- Responsive design.
- State management with a suitable lightweight solution.

Audio

- Web Audio API.
- AudioContext.
- AnalyserNode.
- AudioWorklet where appropriate.
- FFT-based frequency analysis.
- Actual audio decoding and playback.

Graphics

- Canvas 2D.
- WebGL2 for advanced visual rendering.
- Three.js or another suitable graphics library for 2.5D scenes where justified.
- WebGPU only as an optional enhancement, never as the only rendering path.

Video processing

- WebCodecs when supported and appropriate.
- An FFmpeg-based processing engine.
- FFmpeg WASM where practical for local browser processing.
- Optional self-hosted FFmpeg backend for heavier exports.

Storage

- IndexedDB for local project data.
- Blob/Object URL management for temporary media.
- File System Access API where supported.
- Download-based fallback for unsupported browsers.

Backend
Use Node.js or another suitable backend only for functionality that genuinely requires it.

The application should prioritize local processing and local project storage. Users must not have their media silently uploaded to an external cloud service.

An optional self-hosted processing backend may be provided for large files and demanding exports.

Important architectural requirements

Create independent modules for:

- Media importing.
- Audio analysis.
- Beat detection.
- Audio processing.
- Visual rendering.
- Layer management.
- Timeline management.
- Video composition.
- Export and encoding.
- Project persistence.
- Capability detection.
- Resource management.

Do not combine all media processing logic into the UI components.

The preview renderer and final export renderer should use the same underlying composition data so that the exported result accurately reflects the user's project.

---

4. FILE IMPORT AND MEDIA MANAGEMENT

The application must support importing multiple media types.

Audio input

Support where the processing engine permits:

- MP3.
- WAV.
- FLAC.
- AAC.
- M4A.
- OGG.
- Opus.
- AIFF.

Video input

Support where the installed decoding engine permits:

- MP4.
- MOV.
- WebM.
- MKV.
- Other compatible video containers.

Image input

Support:

- PNG.
- JPEG.
- WebP.
- AVIF where available.
- GIF.

Import interface

Create a modern import interface with:

- Drag and drop.
- Browse files.
- Multiple file selection.
- File type detection.
- File size detection.
- Import progress.
- Error messages.
- File preview.
- Media metadata inspection.

After import, display real media information.

For audio:

- Filename.
- Duration.
- File size.
- Codec.
- Bitrate when available.
- Sample rate.
- Bit depth when available.
- Channel count.
- Estimated BPM.
- Audio waveform.

For video:

- Duration.
- Resolution.
- Frame rate.
- Video codec.
- Audio codec.
- Audio channel count.
- Aspect ratio.
- File size.

Do not fabricate metadata when the processing engine cannot retrieve it.

Use an explicit unavailable or unknown state.

Media library

Create an internal media library containing imported assets.

Users must be able to:

- Add multiple assets.
- Rename assets.
- Remove assets from the project.
- Preview assets.
- Replace an asset.
- Reuse an asset in different layers.
- Inspect its metadata.

Use safe resource management. Revoke temporary object URLs and release decoded media resources when they are no longer needed.

---

5. AUDIO ANALYSIS ENGINE

This is one of the most important components.

Build a genuine real-time audio analysis system.

Do not rely on static sample data, artificial waveform animations, or random values.

All audio-reactive behavior must be derived from actual decoded audio.

5.1 Frequency analysis

Implement FFT-based frequency analysis.

Provide adjustable analysis settings:

- FFT size.
- Smoothing.
- Analysis sensitivity.
- Frequency range.
- Update rate where configurable.
- Attack and release smoothing.

Support frequency groups such as:

Band| Approximate range| Typical visual use
Sub-bass| 20–60 Hz| Deep pulses, large scale movement
Bass| 60–250 Hz| Impact, radial expansion
Low-mid| 250–500 Hz| Object movement
Mid| 500–2,000 Hz| Main waveform and motion
High-mid| 2,000–6,000 Hz| Detail and particle activity
Treble| 6,000–12,000 Hz| Sparks and fine effects
Air| 12,000–20,000 Hz| Glow, shimmer and fine particles

Allow the user to customize frequency ranges.

These are starting configurations, not fixed scientific boundaries.

5.2 Audio analysis outputs

Provide real data for:

- Frequency spectrum.
- RMS amplitude.
- Peak amplitude.
- Energy.
- Spectral flux where implemented.
- Low-frequency energy.
- Mid-frequency energy.
- High-frequency energy.
- Waveform samples.
- Beat events.
- Beat intervals.
- Estimated tempo.

5.3 Waveform

Create a detailed waveform visualization.

Requirements:

- Real decoded audio data.
- Zoom controls.
- Horizontal scrolling.
- Playhead.
- Current time.
- Duration.
- Selection range.
- Playback synchronization.

5.4 BPM and beat detection

Implement an actual BPM estimation system.

Provide:

- Automatic tempo estimation.
- Manual BPM input.
- Tap-tempo control.
- Beat markers.
- Beat grid.
- Beat interval display.
- Optional half-time and double-time interpretation.
- Manual beat correction.

Allow BPM adjustments beyond the default detection range through a configurable input.

Support a normal practical range such as 20–400 BPM, while keeping the detection algorithm's own supported range explicit.

An example value of 193 BPM must be valid.

The application must not confuse BPM with bitrate.

5.5 Beat detection accuracy

Tempo estimation is not always unambiguous.

A track may have:

- Half-time interpretation.
- Double-time interpretation.
- Irregular rhythm.
- Tempo changes.
- Weak percussion.
- Non-percussive sections.

Therefore:

- Show the estimated BPM.
- Indicate when confidence is low if confidence data is available.
- Allow manual correction.
- Do not pretend that every tempo estimate is exact.

5.6 Timeline synchronization

All visual elements must synchronize with the actual media playback position.

Implement:

- Play.
- Pause.
- Stop.
- Seek.
- Loop.
- Playback speed.
- Timeline markers.
- Beat synchronization.
- Frame synchronization during export.

Avoid using independent animation timers that slowly drift away from the audio timeline.

---

6. AUDIO-REACTIVE VISUAL MAPPING SYSTEM

Users must be able to decide exactly how the music controls the visuals.

This is a central feature.

Create a visual mapping interface that connects audio analysis outputs to visual parameters.

Audio inputs

Allow mapping from:

- Overall amplitude.
- RMS.
- Peak.
- Sub-bass.
- Bass.
- Low-mid.
- Mid.
- High-mid.
- Treble.
- Air.
- Beat event.
- Beat strength.
- BPM phase.
- Waveform magnitude.

Visual destinations

Allow these signals to control:

- Object scale.
- Object position.
- Rotation.
- Opacity.
- Glow intensity.
- Blur.
- Color intensity.
- Particle emission.
- Particle velocity.
- Particle size.
- Wave amplitude.
- Wave frequency.
- Spectrum height.
- Ring radius.
- Ring thickness.
- Camera movement.
- Camera zoom.
- Camera rotation.
- Background brightness.
- Light intensity.
- Text animation.
- Layer visibility.

Mapping controls

Each mapping must include:

- Input selection.
- Output parameter.
- Minimum value.
- Maximum value.
- Sensitivity.
- Threshold.
- Smoothing.
- Attack.
- Release.
- Inversion.
- Response curve.
- Dead zone.
- Clamp.
- Enable/disable switch.

Allow multiple audio signals to control different parameters simultaneously.

Example:

- Sub-bass controls the scale of a central 3D-like object.
- Bass controls the size of the radial spectrum.
- Mid-frequency controls waveform amplitude.
- High-frequency energy controls particle emission.
- Beat events trigger flashes and camera impact.

Users must be able to customize this behavior without editing source code.

Advanced mapping

Provide:

- Curve editor.
- Preset response curves.
- Custom interpolation.
- Keyframe overrides.
- Multiple mappings per object.
- Mapping groups.
- Reusable mapping presets.

Do not make all visual elements react identically.

---

7. VISUAL COMPOSITION ENGINE — 2D AND 2.5D

The application must have a genuinely customizable visual scene engine.

The visualizer should have depth and multiple independently editable layers.

Do not design the interface around one flat background and one foreground spectrum.

7.1 Layer architecture

Implement a scene graph or equivalent layer system.

Support independent layers such as:

Background layers

- Solid color.
- Gradient.
- Animated gradient.
- Image.
- Video.
- Particle field.
- Star field.
- Noise texture.
- Grid.
- Geometric pattern.
- Abstract animated shapes.
- Procedural backgrounds.

Middle layers

- Waveforms.
- Frequency spectrum.
- Radial visualizers.
- Equalizer objects.
- Particles.
- Rings.
- Geometric structures.
- Floating objects.
- Light rays.
- Reactive meshes.
- Animated typography.

Foreground layers

- Main visualizer object.
- Album artwork.
- Track title.
- Artist name.
- Custom text.
- Logo.
- Decorative overlays.
- Foreground particle effects.
- Reactive light effects.

7.2 Multiple background support

This is mandatory.

Users must be able to create multiple background layers.

For example:

- Layer 1: Dark gradient.
- Layer 2: Moving video background.
- Layer 3: Distant stars.
- Layer 4: Fog and atmospheric particles.
- Layer 5: Geometric grid.
- Layer 6: Lighting effects.

Each layer must have its own controls.

Provide:

- Visibility.
- Opacity.
- Position.
- Scale.
- Rotation.
- Blend mode where supported.
- Blur.
- Color adjustment.
- Speed.
- Offset.
- Audio reactivity.
- Loop settings.
- Depth position.

7.3 2.5D depth system

Implement a practical 2.5D compositing environment.

It should provide:

- Z-depth ordering.
- Perspective scaling.
- Parallax.
- Camera pan.
- Camera zoom.
- Camera tilt.
- Layer depth.
- Depth-based blur where supported.
- Lighting and glow.
- Foreground/middle/background separation.

Allow the user to control the strength of the depth effect.

Do not require a fully complex 3D editor for basic operations.

7.4 Visual richness

The composition should look active and interesting without becoming visually chaotic.

Use multiple levels of movement:

- Slow environmental movement.
- Medium-speed atmospheric motion.
- Fast beat-synchronized effects.
- Occasional high-impact beat events.

Allow users to adjust the intensity.

Avoid excessive flashing, unreadable text, uncontrolled particle density, and visual clutter.

Include a reduced-motion option.

---

8. VISUALIZER OBJECT LIBRARY

Create a modular visualizer library.

Each visualizer must be an independently configurable object.

Provide multiple visualizer families.

A. Waveform family

- Linear waveform.
- Mirrored waveform.
- Circular waveform.
- Radial waveform.
- Oscilloscope.
- Filled waveform.
- Multi-line waveform.
- Ribbon waveform.

B. Spectrum family

- Vertical spectrum bars.
- Mirrored spectrum.
- Circular spectrum.
- Radial spectrum.
- Smooth frequency curve.
- Segmented equalizer.
- Frequency blocks.
- 3D-style spectrum columns.

C. Particle family

- Reactive particle field.
- Circular particle emission.
- Particle trails.
- Explosive beat particles.
- Floating dust.
- Star particles.
- Directional particles.
- Connecting particles.
- Orbiting particles.

D. Geometric family

- Reactive rings.
- Rotating polygons.
- Floating cubes.
- Spheres.
- Wireframes.
- Abstract meshes.
- Expanding circles.
- Layered geometric structures.

E. Atmospheric family

- Light rays.
- Glow fields.
- Moving fog.
- Energy waves.
- Noise distortion.
- Liquid-style motion.
- Plasma-like effects.
- Reactive environmental effects.

F. Typography family

- Animated title.
- Artist text.
- Lyrics or custom text.
- Reactive lettering.
- Character-by-character animation.
- Beat-triggered text movement.

Where an effect is too expensive for the device, reduce its complexity intelligently.

Visualizer object controls

Each object should expose relevant parameters such as:

- Position.
- Size.
- Scale.
- Rotation.
- Color.
- Opacity.
- Thickness.
- Density.
- Speed.
- Glow.
- Blur.
- Distortion.
- Frequency sensitivity.
- Audio source.
- Layer order.
- Blend mode.
- Animation curve.

Do not force every object to share irrelevant controls.

---

9. MANUAL VISUAL CUSTOMIZATION

The user must have extensive creative control.

Provide an inspector panel for the currently selected visual element.

The user should be able to customize an element without writing code.

Required manual controls

- Color picker.
- Gradient editor.
- Opacity.
- Position.
- Scale.
- Rotation.
- Speed.
- Size.
- Thickness.
- Blur.
- Glow.
- Particle density.
- Animation intensity.
- Frequency sensitivity.
- Layer depth.
- Blend mode.
- Visibility.
- Audio mapping.

Animation controls

Provide keyframe animation for supported properties.

Include:

- Add keyframe.
- Remove keyframe.
- Move keyframe.
- Ease-in.
- Ease-out.
- Ease-in-out.
- Linear interpolation.
- Custom curves.
- Loop.
- Reverse.
- Animation duration.

Color system

Allow:

- Solid colors.
- Gradients.
- Multiple color stops.
- Adjustable gradient position.
- Color palettes.
- Color intensity.
- Color transitions.
- Optional audio-reactive color changes.

Do not force a rainbow or preset color scheme on the user.

Allow a restrained single-color visual style as well as more complex multicolor compositions.

Transform controls

Users must be able to:

- Drag objects in the preview.
- Resize objects.
- Rotate objects.
- Use numerical inputs.
- Use alignment guides.
- Snap to center.
- Snap to edges.
- Lock aspect ratio.
- Move elements between layers.

---

10. VISUAL BACKGROUND CUSTOMIZATION

Create a dedicated background editor.

Users must be able to mix several types of backgrounds.

Support:

1. Image background.
2. Video background.
3. Gradient background.
4. Solid color background.
5. Procedural background.
6. Particle background.
7. Grid background.
8. Animated geometric background.
9. Noise or texture background.
10. Multiple combined backgrounds.

Video background controls

- Trim start and end.
- Loop.
- Playback speed.
- Crop.
- Fit.
- Fill.
- Position.
- Zoom.
- Opacity.
- Blur.
- Saturation.
- Brightness.
- Contrast.
- Color tint.
- Audio-reactive effects.
- Video mute.
- Video audio mixing.

Image background controls

- Position.
- Crop.
- Fit.
- Fill.
- Zoom.
- Rotation.
- Opacity.
- Blur.
- Color filter.
- Parallax depth.

Background layering

A video background must not prevent the user from placing other layers above or below it.

Support independent ordering of all compatible layers.

---

11. COMPOSITION TIMELINE AND EDITOR

Provide a timeline-based editing environment.

The timeline must coordinate:

- Audio tracks.
- Video tracks.
- Background layers.
- Visualizer layers.
- Text layers.
- Effects.
- Keyframes.
- Markers.

Timeline features

- Playhead.
- Zoom.
- Scroll.
- Track selection.
- Track locking.
- Track visibility.
- Track mute.
- Clip trimming.
- Clip repositioning.
- Clip duration.
- Loop range.
- Beat markers.
- Keyframe display.
- Snap to beat.
- Snap to frame.
- Undo and redo.

Allow multiple video clips and image assets in one composition where practical.

Playback synchronization

Preview playback must follow the actual project timeline.

The exported composition must reproduce the same timing.

Do not rely on the current browser screen recording as the final rendering mechanism.

Build a deterministic composition renderer.

---

12. AUDIO PROCESSING AND EXPORT

Audio processing must be a genuine functional module.

Provide a dedicated audio export panel.

Audio output formats

Support where the processing engine permits:

- MP3.
- WAV.
- FLAC.
- AAC.
- M4A.
- OGG.
- Opus.

MP3 bitrate control

Provide selectable MP3 output bitrates, including:

- 64 kbps.
- 96 kbps.
- 128 kbps.
- 160 kbps.
- 192 kbps.
- 224 kbps.
- 256 kbps.
- 320 kbps.

Support CBR and VBR modes where available.

320 kbps must be a valid MP3 output setting when the selected encoder supports it.

Do not invent unsupported MP3 bitrate values.

WAV controls

Provide:

- PCM 16-bit.
- PCM 24-bit.
- PCM 32-bit where supported.
- Sample rate selection.
- Channel configuration.

Possible sample rate choices:

- 22.05 kHz.
- 44.1 kHz.
- 48 kHz.
- 88.2 kHz.
- 96 kHz.
- 192 kHz where supported.

Do not silently claim a higher bit depth or sample rate than the encoder actually produces.

Other audio controls

Provide:

- Output format.
- Bitrate.
- Sample rate.
- Bit depth when applicable.
- Mono/stereo where supported.
- Output filename.
- Metadata preservation where supported.
- Quality preset.
- Progress indicator.

Audio enhancement options

Where technically supported, implement:

- Volume adjustment.
- Gain.
- Fade-in.
- Fade-out.
- Trim.
- Normalize.
- Peak normalization.
- Loudness normalization.
- Equalizer.
- High-pass filter.
- Low-pass filter.
- Stereo balance.
- Channel conversion.

Do not apply destructive processing without showing the user the selected settings.

Quality warning

If a lossy source is converted to a higher bitrate, explain that this does not restore the original lost information.

Do not label an upscaled lossy file as lossless or studio-quality.

---

13. VIDEO EXPORT SYSTEM

The application must export real video files.

Do not merely display a preview and pretend the video was rendered.

Output formats

Support where the selected encoder permits:

- MP4.
- WebM.
- Other genuinely supported formats.

Video codec options

Evaluate supported encoders such as:

- H.264/AVC.
- VP9.
- AV1 where practical and supported.

Do not expose an encoder that is unavailable in the actual processing build.

Resolution settings

Provide presets:

- 480p.
- 720p.
- 1080p.
- 1440p.
- 2160p / 4K.

Also provide custom width and height.

Aspect ratios

Provide:

- 16:9.
- 9:16.
- 1:1.
- 4:5.
- 3:2.
- 21:9.
- Custom ratio.

The preview must reflect the chosen export dimensions.

Frame rate

Provide:

- 24 FPS.
- 25 FPS.
- 30 FPS.
- 50 FPS.
- 60 FPS.

Offer other frame rates only where the rendering and encoding engine supports them.

Video quality

Provide:

- Quality presets.
- Target video bitrate where supported.
- Constant-quality controls where supported.
- File-size estimation when reasonably possible.
- Estimated rendering duration where available.

Keep audio bitrate controls separate from video bitrate controls.

Export options

- Include original audio.
- Include processed audio.
- Mute original video.
- Mix original and replacement audio.
- Select audio start offset.
- Audio fade-in/out.
- Select video duration.
- Loop background.
- Include ending fade.
- Include metadata where supported.

Export progress

Display:

- Export stage.
- Percentage when determinable.
- Current rendering time.
- Total duration.
- Processing status.
- Error details.
- Cancel button.
- Retry button.

Do not show fabricated percentages.

Export verification

After export:

- Check that the file exists.
- Check that the file is not empty.
- Check that the container can be parsed.
- Check the video stream.
- Check the audio stream when expected.
- Check the output duration.
- Verify the resolution.
- Verify the encoding settings where metadata permits.
- Provide a playback preview.

The application must not declare success merely because an encoder process was started.

---

14. RESPONSIVE UI/UX DESIGN

The visual interface must be professional and visually engaging.

It should look like a premium creative-production application, not a generic administration dashboard.

Use a dark modern interface by default.

Design direction

- Dark charcoal/near-black foundation.
- Clear contrast.
- Subtle glass effects where appropriate.
- Carefully controlled lighting accents.
- Smooth transitions.
- Consistent spacing.
- Professional typography.
- Strong visual hierarchy.
- Attractive but readable controls.

Do not use glassmorphism everywhere.

Prioritize clarity over decoration.

Desktop layout

Create a multi-panel workspace:

Left sidebar

- Media library.
- Project assets.
- Visualizer library.
- Background library.
- Effects.
- Layers.

Main workspace

- Large preview canvas.
- Playback controls.
- Composition guides.
- Selection handles.

Right inspector

- Selected object settings.
- Color controls.
- Transform controls.
- Audio reactivity.
- Animation settings.
- Layer properties.

Bottom panel

- Timeline.
- Audio waveform.
- Video tracks.
- Visualizer tracks.
- Keyframes.
- Beat markers.

Allow resizable panels where practical.

Mobile layout

Do not simply shrink the desktop layout.

Create a dedicated mobile interaction layout.

Requirements:

- Responsive preview canvas.
- Touch-friendly controls.
- Collapsible panels.
- Bottom navigation or compact tool navigation.
- Swipe-friendly media browser.
- Simplified layer management.
- Context-sensitive inspector.
- Expandable timeline.
- Large playback controls.
- Touch-based object positioning.
- Avoid horizontal overflow.

Mobile devices should be able to complete essential workflows.

Advanced editing tools may use compact panels or progressive disclosure.

Tablet layout

Provide an intermediate layout that makes practical use of available space.

Accessibility

Support:

- Keyboard navigation.
- Readable labels.
- Visible focus indicators.
- Adequate color contrast.
- Reduced motion.
- Screen-reader-friendly controls where appropriate.

---

15. PROJECT MANAGEMENT AND PERSISTENCE

Users must be able to save their work.

Implement a project format containing:

- Project metadata.
- Composition settings.
- Layer definitions.
- Asset references.
- Timeline.
- Keyframes.
- Audio mappings.
- Visualizer configuration.
- Export settings.

Project features

- New project.
- Save.
- Save As.
- Open project.
- Rename project.
- Duplicate project.
- Delete project.
- Autosave.
- Recovery after unexpected closure.
- Undo.
- Redo.
- Export project package.

Create a portable project package where practical.

A project package may include a manifest and imported assets.

Clearly indicate when a project references media files that have not been packaged.

Never silently lose a project's visual configuration.

---

16. PERFORMANCE AND DEVICE ADAPTATION

The application must be usable on mobile hardware as well as desktop computers.

Do not assume that users have powerful GPUs or large amounts of RAM.

Implement adaptive rendering.

Performance modes

Provide:

- Performance mode.
- Balanced mode.
- Quality mode.

Adaptive behavior

Adjust:

- Particle count.
- Render resolution.
- Preview frame rate.
- Blur quality.
- Shadow quality.
- Visual effect complexity.
- Texture resolution.
- Background processing.

The exported resolution must remain independent of the preview quality when the export engine supports it.

Memory management

- Do not decode unnecessary assets.
- Release unused bitmaps.
- Dispose of graphics resources.
- Reuse render buffers.
- Avoid duplicated audio buffers.
- Process large files incrementally.
- Avoid loading an entire large video into memory.
- Provide explicit resource cleanup.

Thermal and battery awareness

On mobile:

- Provide lower preview quality.
- Reduce unnecessary continuous rendering.
- Pause rendering when the editor is inactive where appropriate.
- Avoid unnecessary high-frequency processing.
- Warn when a demanding export may overload the device.
- Allow export through an optional self-hosted backend.

Do not make performance promises without measurements.

---

17. EXPORT ENGINE ARCHITECTURE

Build an abstraction layer for media processing.

The application should evaluate the actual device and engine capabilities before starting export.

Possible paths:

Path A — Browser-native encoding

Use WebCodecs and a compatible muxing implementation when supported.

Path B — FFmpeg WASM

Use for workloads that are suitable for browser-local processing.

Do not assume it has desktop-native performance.

Path C — Self-hosted FFmpeg processing

For large videos and demanding exports, allow an optional backend hosted by the user.

The backend must:

- Accept authenticated processing jobs.
- Validate uploaded media.
- Enforce size and duration limits.
- Process files in isolated temporary locations.
- Report actual progress.
- Support cancellation.
- Clean up temporary files.
- Return the generated output.
- Avoid permanent media retention unless explicitly configured.

Automatic engine selection

Before export, inspect:

- Browser support.
- Codec support.
- Resolution support.
- Memory constraints.
- Expected processing load.
- Hardware capability where discoverable.

Choose a supported path or explain why export cannot proceed.

Do not silently change a user's codec or quality selection.

If a selected export configuration is unavailable, offer a clear alternative.

---

18. SECURITY, PRIVACY AND MEDIA SAFETY

All media imported by the user must be treated as untrusted input.

Implement:

- File type validation.
- File size limits.
- Safe temporary file handling.
- Safe media decoding.
- Protection against path traversal.
- Backend input validation.
- Resource limits.
- Upload cancellation.
- Temporary-file cleanup.

The application must never upload user files to external services without explicit consent.

Local processing should be the preferred option.

If optional server processing is used, make the destination and upload behavior clear.

Do not execute embedded scripts or arbitrary media metadata.

Dependency licensing

Audit all media-processing dependencies and codec builds.

In particular:

- Verify FFmpeg build configuration.
- Inspect optional GPL components.
- Check encoder licensing.
- Include required attributions and license notices.
- Do not distribute binaries without understanding their licensing obligations.

---

19. VISUAL PRESETS AND STARTER COMPOSITIONS

Provide an initial collection of genuinely useful presets.

Presets should be starting points, not locked templates.

Create categories:

Electronic / EDM

- Neon pulse.
- Radial energy.
- Frequency tunnel.
- Reactive particle storm.
- Geometric spectrum.

Synthwave

- Retro grid.
- Neon horizon.
- Sunset motion.
- Retro waveform.

Rock / Metal

- Aggressive waveform.
- Impact particles.
- Energy bursts.
- Distorted spectrum.

Ambient

- Floating particles.
- Soft atmospheric movement.
- Expanding rings.
- Minimal organic waves.

Hip-Hop / Trap

- Bass impact.
- Pulsating typography.
- Radial bars.
- Beat-synchronized flashes.

Minimal

- Single-color waveform.
- Clean circular spectrum.
- Thin reactive lines.
- Subtle particles.

Each preset must contain real editable scene layers and real audio mappings.

Do not create presets that are just static screenshots.

Users must be able to:

- Open a preset.
- Modify any supported parameter.
- Add or remove layers.
- Change colors.
- Replace backgrounds.
- Save the modified version as a new preset.

---

20. IMPLEMENTATION AND TESTING REQUIREMENTS

Do not write the entire application as one unverified code dump.

Develop the application in logical phases while maintaining an integrated, runnable project.

Phase 1 — Foundation

- Repository setup.
- Application architecture.
- Responsive UI framework.
- Project state.
- Media import.
- Media metadata inspection.

Phase 2 — Audio engine

- Playback.
- Waveform.
- FFT.
- Frequency bands.
- RMS and peak.
- BPM estimation.
- Beat markers.
- Audio mapping.

Phase 3 — Visual engine

- Scene graph.
- Layer management.
- 2D rendering.
- 2.5D rendering.
- Visualizer library.
- Background editor.
- Manual controls.

Phase 4 — Timeline

- Audio tracks.
- Video tracks.
- Visual layers.
- Playhead.
- Keyframes.
- Beat synchronization.
- Undo/redo.

Phase 5 — Media processing

- Audio processing.
- Audio export.
- Video input processing.
- Audio extraction.
- Video composition.
- Video encoding.
- Export verification.

Phase 6 — Project system

- Autosave.
- Project reopening.
- Asset management.
- Portable project package.

Phase 7 — Performance and security

- Adaptive preview.
- Memory management.
- Mobile optimization.
- Input validation.
- Processing limits.
- Dependency and license review.

Phase 8 — Final verification

- Unit tests.
- Integration tests.
- Browser tests.
- Media fixture tests.
- Export tests.
- Responsive tests.
- Performance tests.
- Final build.

After every phase, ensure the project still builds and existing functionality continues to work.

---

21. REQUIRED ACCEPTANCE TESTS

The following workflows must be tested with real test files.

Test A — MP3 to visual video

1. Import an MP3.
2. Display its actual metadata.
3. Generate an actual waveform.
4. Estimate its BPM.
5. Allow BPM correction.
6. Create a visualizer.
7. Add multiple background layers.
8. Add foreground visual objects.
9. Map bass to object scale.
10. Map treble to particles.
11. Preview the composition.
12. Export MP4.
13. Confirm that the exported video contains the audio.
14. Reopen the generated file.

Test B — Existing video enhancement

1. Import a video.
2. Read its actual resolution and duration.
3. Preview its original content.
4. Add visualizer layers.
5. Add image and video backgrounds.
6. Configure original audio.
7. Add visual effects.
8. Export a real video.
9. Verify audio/video synchronization.

Test C — MP3 bitrate conversion

1. Import an MP3.
2. Inspect its actual properties.
3. Export at 128 kbps.
4. Export at 192 kbps.
5. Export at 320 kbps.
6. Inspect the actual output bitrate and codec.
7. Confirm output files are playable.
8. Confirm that the application does not claim recovered quality.

Test D — WAV processing

1. Import WAV.
2. Inspect sample rate and bit depth where available.
3. Export PCM 16-bit.
4. Export PCM 24-bit where supported.
5. Inspect the resulting file metadata.
6. Confirm output validity.

Test E — Mobile responsiveness

Test:

- Narrow portrait screen.
- Larger phone screen.
- Tablet.
- Desktop.

Confirm:

- No broken navigation.
- No inaccessible controls.
- No forced horizontal scrolling in the primary workspace.
- Preview remains usable.
- Import works.
- Timeline remains accessible.
- Essential workflows are available.

Test F — Reliability

Test:

- Unsupported file.
- Invalid media.
- Very large media.
- Interrupted export.
- Cancelled export.
- Low-memory conditions.
- Insufficient storage.
- Repeated import and export.
- Project recovery.

---

22. DEFINITION OF DONE

The application is not complete merely because the interface looks attractive.

It must satisfy the following:

- Real audio import.
- Real video import.
- Real audio playback.
- Real waveform generation.
- Real frequency analysis.
- Real BPM estimation.
- Real beat synchronization.
- Functional audio-to-visual mappings.
- Multiple editable background layers.
- Multiple foreground layers.
- 2D and 2.5D composition.
- Manual customization.
- Timeline editing.
- Audio conversion.
- MP3 320 kbps export when supported.
- WAV settings where supported.
- Real video rendering.
- Resolution selection.
- Frame-rate selection.
- Audio/video synchronization.
- Save and reopen projects.
- Responsive mobile and desktop interfaces.
- Resource management.
- Error handling.
- Automated verification.

A feature that is only a visual placeholder must not be marked complete.

A control must perform its advertised function.

A successful export must produce an actual playable file.

---

23. FINAL AUDIT AND CROSS-CHECK

Before reporting completion, perform a second independent review.

Inspect the application from the perspective of:

1. A normal user.
2. A professional music visualizer creator.
3. An audio engineer.
4. A video editor.
5. A mobile-device user.
6. A software tester.

Look specifically for:

- Missing functions.
- Misleading controls.
- Broken synchronization.
- Inconsistent preview/export.
- Poor mobile usability.
- Unsupported codecs.
- Incorrect metadata.
- Fake analysis values.
- Unhandled errors.
- Memory leaks.
- Lost project data.
- Export corruption.
- Performance bottlenecks.

Do not assume the initial implementation is correct.

Fix defects discovered during this second review.

If new problems are found, repeat the relevant tests.

---

24. FINAL ENGINEERING REPORT

At the end, provide:

A. Project summary

Describe the actual functionality implemented.

B. Architecture

Explain the frontend, audio engine, visual engine, export engine, and storage architecture.

C. Files created and modified

Provide file paths and describe each responsibility.

D. Implemented features

Distinguish fully working, partially working, and unsupported functionality.

E. Dependencies

List libraries, versions, purposes, and licenses.

F. Test report

Show tests actually executed, including passed, failed, skipped, and not executed.

G. Export verification

Provide actual tested media configurations and results.

H. Performance report

Describe the tested devices or environments, rendering behavior, and known limitations.

I. Known limitations

Be honest about browser-specific and device-specific constraints.

J. Final release assessment

Choose one:

- NOT READY.
- PARTIALLY IMPLEMENTED.
- FUNCTIONALLY COMPLETE.
- VERIFIED RELEASE CANDIDATE.

Do not select VERIFIED RELEASE CANDIDATE unless the required build and acceptance tests were actually performed.

---

25. NON-NEGOTIABLE DEVELOPMENT RULES

You must not:

- Build only a static UI.
- Make fake waveform animations.
- Use random frequency values as audio analysis.
- Generate fake BPM measurements.
- Pretend an export completed.
- Offer unsupported codecs.
- Confuse BPM with audio bitrate.
- Confuse MP3 bitrate with WAV bit depth.
- Claim that upscaling bitrate improves source quality.
- Restrict backgrounds to one layer.
- Restrict users to predefined visualizer presets.
- Make all visual elements move in the same way.
- Render the editor interface as a substitute for a true composition export.
- Ignore mobile performance.
- Hide errors.
- Claim that a feature works without testing it.

Every major function must be connected to its actual processing engine.

Every visible control must have a working behavior.

Every processing operation must return a real result or an honest error.

---

26. FINAL INSTRUCTION

Begin by examining the available development environment and selecting the appropriate implementation architecture.

Create a complete project structure.

Then implement the application in phases, ensuring that each phase is integrated with the others.

Do not stop after writing a project plan.

Do not stop after building the UI.

Do not stop after implementing a visual preview.

The objective is to deliver a complete and usable application that can import real media, analyze real audio, create rich customizable visual compositions, and export real audiovisual files.

Use engineering judgment to add missing functionality that is necessary for a professional and reliable application.

Before declaring the project complete, independently cross-check the implementation against every major requirement in this specification.

Final product vision:

PulseCanvas Studio must give users the ability to turn an ordinary audio file into a visually rich, layered, dynamic audiovisual production, with control over how the music behaves, how the scene looks, how each layer reacts, and how the final video is rendered.

Build the real product, not a demonstration of the idea.