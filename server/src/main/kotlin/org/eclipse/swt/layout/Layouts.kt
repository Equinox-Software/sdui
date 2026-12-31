package org.eclipse.swt.layout

import org.eclipse.swt.SWT
import org.eclipse.swt.widgets.Control

/** Layouts recorded on [org.eclipse.swt.widgets.Composite] and translated by the bridge. */
interface Layout

open class FillLayout @JvmOverloads constructor(
    var type: Int = SWT.HORIZONTAL,
    var marginWidth: Int = 0,
    var marginHeight: Int = 0,
    var spacing: Int = 0,
) : Layout

open class RowLayout @JvmOverloads constructor(
    var type: Int = SWT.HORIZONTAL,
    var wrap: Boolean = false,
    var fill: Boolean = true,
    var justify: Boolean = false,
    var center: Boolean = false,
    var marginWidth: Int = 5,
    var marginHeight: Int = 5,
    var marginLeft: Int = marginWidth,
    var marginRight: Int = marginWidth,
    var marginTop: Int = marginHeight,
    var marginBottom: Int = marginHeight,
    var spacing: Int = 3,
) : Layout

open class RowData @JvmOverloads constructor(
    var width: Int = SWT.DEFAULT,
    var height: Int = SWT.DEFAULT,
    var exclude: Boolean = false,
)

open class GridLayout @JvmOverloads constructor(
    var numColumns: Int = 1,
    var makeColumnsEqualWidth: Boolean = false,
    var marginWidth: Int = 5,
    var marginHeight: Int = 5,
    var horizontalSpacing: Int = 5,
    var verticalSpacing: Int = 5,
    var marginLeft: Int = marginWidth,
    var marginRight: Int = marginWidth,
    var marginTop: Int = marginHeight,
    var marginBottom: Int = marginHeight,
) : Layout

open class GridData {
    var horizontalAlignment: Int = SWT.BEGINNING
    var verticalAlignment: Int = SWT.CENTER
    var grabExcessHorizontalSpace: Boolean = false
    var grabExcessVerticalSpace: Boolean = false
    var horizontalSpan: Int = 1
    var verticalSpan: Int = 1
    var widthHint: Int = SWT.DEFAULT
    var heightHint: Int = SWT.DEFAULT
    var horizontalIndent: Int = 0
    var verticalIndent: Int = 0
    var exclude: Boolean = false

    constructor()

    constructor(
        horizontalAlignment: Int,
        verticalAlignment: Int,
        grabExcessHorizontalSpace: Boolean,
        grabExcessVerticalSpace: Boolean,
    ) {
        this.horizontalAlignment = horizontalAlignment
        this.verticalAlignment = verticalAlignment
        this.grabExcessHorizontalSpace = grabExcessHorizontalSpace
        this.grabExcessVerticalSpace = grabExcessVerticalSpace
    }

    constructor(
        horizontalAlignment: Int,
        verticalAlignment: Int,
        grabExcessHorizontalSpace: Boolean,
        grabExcessVerticalSpace: Boolean,
        horizontalSpan: Int,
        verticalSpan: Int,
    ) {
        this.horizontalAlignment = horizontalAlignment
        this.verticalAlignment = verticalAlignment
        this.grabExcessHorizontalSpace = grabExcessHorizontalSpace
        this.grabExcessVerticalSpace = grabExcessVerticalSpace
        this.horizontalSpan = horizontalSpan
        this.verticalSpan = verticalSpan
    }

    fun horizontalSpan(span: Int) = apply { horizontalSpan = span }
    fun verticalSpan(span: Int) = apply { verticalSpan = span }
    fun widthHint(width: Int) = apply { widthHint = width }
    fun heightHint(height: Int) = apply { heightHint = height }
    fun exclude(exclude: Boolean) = apply { this.exclude = exclude }
    fun grabExcessHorizontalSpace(grab: Boolean) = apply { grabExcessHorizontalSpace = grab }
    fun grabExcessVerticalSpace(grab: Boolean) = apply { grabExcessVerticalSpace = grab }
}

open class StackLayout @JvmOverloads constructor(
    var marginWidth: Int = 0,
    var marginHeight: Int = 0,
    var topControl: Control? = null,
) : Layout

open class FormLayout @JvmOverloads constructor(
    var marginWidth: Int = 0,
    var marginHeight: Int = 0,
    var marginLeft: Int = marginWidth,
    var marginRight: Int = marginWidth,
    var marginTop: Int = marginHeight,
    var marginBottom: Int = marginHeight,
    var spacing: Int = 0,
) : Layout

open class FormAttachment @JvmOverloads constructor(
    var numerator: Int = 0,
    var denominator: Int = 100,
    var offset: Int = 0,
    var control: Control? = null,
    var alignment: Int = SWT.LEFT,
)

open class FormData @JvmOverloads constructor(
    var width: Int = SWT.DEFAULT,
    var height: Int = SWT.DEFAULT,
    var left: FormAttachment? = null,
    var right: FormAttachment? = null,
    var top: FormAttachment? = null,
    var bottom: FormAttachment? = null,
)
