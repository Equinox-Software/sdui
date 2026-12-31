package com.example.garden;

import com.eclipsesource.tabris.ui.PageData;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.ProgressBar;
import org.eclipse.swt.widgets.Text;

public class PlantPage extends GardenPage {
  private static final int ROWS = 3;

  public PlantPage() {
    setTitle(Messages.title);
  }

  @Override
  public void createContent(Composite parent, PageData data) {
    GridLayout layout = new GridLayout(2, false);
    parent.setLayout(layout);

    for (int i = 0; i < ROWS; i++) {
      Label label = new Label(parent, SWT.NONE);
      label.setText("Plant " + (i + 1));
      Text amount = new Text(parent, SWT.BORDER);
      amount.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    }
    if (ROWS > 5) {
      new Label(parent, SWT.NONE).setText("Never shown");
    }

    Label potLabel = new Label(parent, SWT.NONE);
    potLabel.setText(Messages.potSize);
    Combo pot = new Combo(parent, SWT.DROP_DOWN);
    pot.setItems(new String[] { "Small", "Medium", "Large" });
    pot.select(1);
    pot.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    Button remind = new Button(parent, SWT.CHECK);
    remind.setText(Messages.remind);
    remind.setSelection(true);
    remind.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

    ProgressBar progress = new ProgressBar(parent, SWT.HORIZONTAL);
    progress.setMinimum(0);
    progress.setMaximum(10);
    progress.setSelection(3);
    progress.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

    Button water = new Button(parent, SWT.PUSH);
    water.setText(Messages.water);
    water.setLayoutData(new GridData(SWT.FILL, SWT.END, true, true, 2, 1));
    water.addSelectionListener(new org.eclipse.swt.events.SelectionAdapter() {
      @Override
      public void widgetSelected(org.eclipse.swt.events.SelectionEvent e) {
        if (progress.getSelection() < progress.getMaximum()) {
          progress.setSelection(progress.getSelection() + 1);
        }
      }
    });
  }
}
