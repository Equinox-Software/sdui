package org.eclipse.swt.custom

import org.eclipse.swt.SWT
import org.eclipse.swt.widgets.Composite
import org.eclipse.swt.widgets.Control

/** Headless ScrolledComposite: remembers its content so the bridge can unwrap it. */
open class ScrolledComposite @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.H_SCROLL or SWT.V_SCROLL,
) : Composite(parent, style) {
    var content: Control? = null
    var expandHorizontal: Boolean = true
    var expandVertical: Boolean = true
    var minWidth: Int = 0
    var minHeight: Int = 0

}

/** Clear-label stand-in; rendered like Label. */
open class CLabel @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.NONE,
) : org.eclipse.swt.widgets.Label(parent, style)
