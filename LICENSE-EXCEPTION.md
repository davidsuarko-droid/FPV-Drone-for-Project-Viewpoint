# Linking exception

This mod is under GPL-3.0-or-later (`LICENSE`), with an exception added to it; its text is below.
The reason is simple: by its nature the mod **cannot** run apart from closed code. Its jar is loaded
into the same virtual machine as the game, calls `zombie.*` classes, is loaded by the ZombieBuddy
patcher and uses Project Viewpoint's API. Without the exception, anyone who wanted to distribute a
derivative would, on a strict reading of the GPL, have to provide the source of the whole combined
work, the game itself included, which they cannot do.

The exception removes exactly that impossibility and nothing more. A derivative of our code still
has to be open.

---

## Text of the exception

> Additional permission under GNU GPL version 3 section 7.
>
> In addition to the permissions granted by the GNU General Public License version 3, the
> copyright holders of this program give you permission to link, combine and distribute this
> program in combination with Project Zomboid, its runtime, and the programs required to load
> this program into that runtime — namely the ZombieBuddy loader and Project Viewpoint — even
> though those programs are distributed under terms incompatible with the GNU GPL, and without
> any obligation to provide the source code of those programs.
>
> This permission covers only the programs named above and whatever is required to run this
> program inside Project Zomboid. It does not permit distributing this program, or works
> derived from it, in closed form.
>
> If you modify this program, you may remove this additional permission from your version; you
> are not required to, and it survives in a modified version unless you remove it.

---

## What the exception does **not** do

- It does not let anyone close a derivative of our code. A fork of the mod stays open.
- It does not cover third-party add-ons. An add-on that uses our code stays under the GPL, so it
  has to be open. This is a decision, not an oversight: see the section on add-ons in
  `CONTRIBUTING.md`.
