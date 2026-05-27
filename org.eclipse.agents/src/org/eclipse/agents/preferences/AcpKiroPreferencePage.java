/*******************************************************************************
 * Copyright (c) 2026 Amazon Web Services and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Amazon Web Services - initial API and implementation
 *******************************************************************************/
package org.eclipse.agents.preferences;

import org.eclipse.agents.Activator;
import org.eclipse.agents.chat.controller.AgentController;
import org.eclipse.agents.chat.controller.IAgentServiceListener;
import org.eclipse.agents.services.agent.IAgentService;
import org.eclipse.agents.services.agent.KiroService;
import org.eclipse.agents.services.protocol.AcpSchema.InitializeResponse;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.PlatformUI;

public class AcpKiroPreferencePage extends PreferencePage implements
		IAgentServiceListener, IWorkbenchPreferencePage, SelectionListener {

	private final String kiroPreferenceId = new KiroService().getStartupCommandPreferenceId();

	private Text input;
	private Button start, stop;
	private Text status;

	@Override
	protected Control createContents(Composite ancestor) {
		Composite parent = new Composite(ancestor, SWT.NONE);
		GridLayout layout = new GridLayout();
		layout.numColumns = 4;
		layout.marginHeight = 0;
		layout.marginWidth = 0;
		parent.setLayout(layout);
		parent.setLayoutData(new GridData());

		Label instructions = new Label(parent, SWT.WRAP);
		instructions.setText("Kiro CLI connects via ACP (Agent Client Protocol) over stdin/stdout.");
		GridData gd = new GridData(SWT.BEGINNING, SWT.BEGINNING, true, false, 4, 1);
		gd.widthHint = convertWidthInCharsToPixels(80);
		instructions.setLayoutData(gd);

		Label label = new Label(parent, SWT.NONE);
		label.setText("Startup Command:");
		label.setLayoutData(new GridData(SWT.BEGINNING, SWT.BEGINNING, true, false, 4, 1));

		input = new Text(parent, SWT.MULTI | SWT.BORDER);
		input.setLayoutData(new GridData(SWT.FILL, SWT.BEGINNING, true, false, 4, 1));
		((GridData) input.getLayoutData()).minimumHeight = 30;

		start = new Button(parent, SWT.PUSH);
		start.setText("Start");
		start.setLayoutData(new GridData(SWT.BEGINNING, SWT.BEGINNING, false, false, 1, 1));
		start.addSelectionListener(this);

		stop = new Button(parent, SWT.PUSH);
		stop.setText("Stop");
		stop.setLayoutData(new GridData(SWT.BEGINNING, SWT.BEGINNING, false, false, 1, 1));
		stop.addSelectionListener(this);

		status = new Text(parent, SWT.MULTI | SWT.BORDER | SWT.READ_ONLY);
		status.setLayoutData(new GridData(SWT.FILL, SWT.BEGINNING, true, false, 4, 1));
		((GridData) status.getLayoutData()).minimumHeight = 100;

		PlatformUI.getWorkbench().getHelpSystem().setHelp(parent,
				"org.eclipse.agents.preferences.AcpKiroPreferencePage");

		loadPreferences();
		updateEnablement();
		updateStatus();

		return parent;
	}

	@Override
	public void init(IWorkbench workbench) {
		setPreferenceStore(Activator.getDefault().getPreferenceStore());
		AgentController.instance().addAgentListener(this);
	}

	private void updateEnablement() {
		for (IAgentService service : AgentController.instance().getAgents()) {
			if (service instanceof KiroService) {
				start.setEnabled(!service.isRunning() && !service.isScheduled());
				stop.setEnabled(service.isRunning());
			}
		}
	}

	private void updateStatus() {
		for (IAgentService service : AgentController.instance().getAgents()) {
			if (service instanceof KiroService) {
				if (service.isRunning() && service.getInitializeResponse() != null) {
					InitializeResponse response = service.getInitializeResponse();
					StringBuffer buffer = new StringBuffer();
					buffer.append("Kiro CLI Features:");
					buffer.append("\n  Load Prior Sessions: " + response.agentCapabilities().loadSession());
					buffer.append("\n  Image Support: " + response.agentCapabilities().promptCapabilities().image());
					status.setText(buffer.toString());
				} else if (service.isScheduled()) {
					status.setText("Starting");
				} else {
					status.setText("Stopped");
				}
			}
		}
	}

	private void loadPreferences() {
		IPreferenceStore store = getPreferenceStore();
		input.setText(store.getString(kiroPreferenceId));
	}

	private void savePreferences() {
		IPreferenceStore store = getPreferenceStore();
		String preference = input.getText().replaceAll("\r\n", "\n");
		store.setValue(kiroPreferenceId, preference);
	}

	@Override
	public boolean performOk() {
		savePreferences();
		return super.performOk();
	}

	@Override
	protected void performDefaults() {
		IPreferenceStore store = getPreferenceStore();
		input.setText(store.getDefaultString(kiroPreferenceId));
	}

	@Override
	public void widgetSelected(SelectionEvent event) {
		if (event.getSource() == start) {
			for (IAgentService service : AgentController.instance().getAgents()) {
				if (service instanceof KiroService) {
					service.schedule();
					updateEnablement();
				}
			}
		} else if (event.getSource() == stop) {
			for (IAgentService service : AgentController.instance().getAgents()) {
				if (service instanceof KiroService) {
					service.stop();
					service.unschedule();
					updateEnablement();
				}
			}
		}
	}

	@Override
	public void widgetDefaultSelected(SelectionEvent event) {
		widgetSelected(event);
	}

	@Override
	public void dispose() {
		super.dispose();
		AgentController.instance().removeAgentListener(this);
	}

	@Override
	public void agentStarted(IAgentService service) {
		if (service instanceof KiroService) {
			Activator.getDisplay().asyncExec(() -> { updateEnablement(); updateStatus(); });
		}
	}

	@Override
	public void agentStopped(IAgentService service) {
		if (service instanceof KiroService) {
			Activator.getDisplay().asyncExec(() -> { updateEnablement(); updateStatus(); });
		}
	}

	@Override
	public void agentScheduled(IAgentService service) {
		if (service instanceof KiroService) {
			Activator.getDisplay().asyncExec(() -> { updateEnablement(); updateStatus(); });
		}
	}

	@Override
	public void agentFailed(IAgentService service) {
		if (service instanceof KiroService) {
			Activator.getDisplay().asyncExec(() -> { updateEnablement(); updateStatus(); });
		}
	}
}
