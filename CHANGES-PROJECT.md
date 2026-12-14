# PROJECT / RECORDINGS changes

* MAKE now opens PROJECT by default. SAVE confirms and starts the job; CANCEL or Back returns to episodes without starting it. In SETTINGS, uncheck “auto show PROJECT screen” and save to restore the previous immediate MAKE behavior. Existing installations default to enabled.
* RECORDINGS labels use the title and author captured when the job was created. Missing values are shown as Untitled and Unknown, including on older jobs. A newly created job is scrolled into view; ordinary visits do not force scrolling to the bottom.
* New output files use `author-title-yyyy-MM-dd--HH-mm.ogg`, in local time at MAKE. Cyrillic Russian letters are transliterated, unsafe/unsupported characters become hyphens, empty components become Unknown/Untitled, and components are bounded. If another output has the same name, `-2`, `-3`, etc. is added before `.ogg` to avoid overwriting. Existing recordings keep their old filenames. Sharing reports the actual filename.
* BW converts the current project image to grayscale as an editable draft. SAVE commits it; CANCEL leaves the original and past recordings untouched.
* No runtime dependencies were added. This change has not been verified on a device. Earlier build, test and APK-size claims elsewhere in the repository refer to the original version, not this modified version.
