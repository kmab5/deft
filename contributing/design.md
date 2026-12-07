# Interface conventions

Deft uses Paper and Ink themes. Choose colors, typography, corner radii and motion from the Compose design system. Keep the same action recognizable in both themes. Switch thumbs, field outlines and selected icons must stay visible against their immediate background in both states.

## Library and settings

- Give book cards a subtle border, lift and consistent internal spacing. Align title and author across cards. Use `<no-title>` and `<no-author>` for missing metadata.
- Keep search, filter, sort and display controls near the collection they affect. Remember the last selection and show it in the options popup.
- Keep bulk selection counts and actions reachable while scrolling. Provide an accessible alternative to long press. Pin confirmation on long pickers.
- Organize settings by task. Use icons with descriptive labels for destinations. Align related controls and keep descriptions, values and actions together.
- Contain scan progress in a panel. Let readers open added, skipped and failed item details. Put transient feedback in dismissible bottom notices.

## Reader and tracking

- Give text and page images the available reading space. Keep reader chrome temporary. Put frequent actions within reach and secondary settings in grouped sheets.
- Keep the current book, progress and primary reading action prominent on the book page. Give history and edition actions their own sections.
- Keep notes, dates and ratings compact and labeled. Preserve reading position when a sheet closes. Put calendar expansion beside its heading.
- Animate state changes without blocking input. Respect Android animation settings. Describe icon actions for accessibility, expose selection states and allow labels to wrap.

Compare changed screens at normal and 150% font scale, in portrait and landscape, in both themes. Navigate primary actions using TalkBack. Check long titles, empty collections, missing metadata, loading and errors. Use the existing screenshot fixtures to review visual regressions.
