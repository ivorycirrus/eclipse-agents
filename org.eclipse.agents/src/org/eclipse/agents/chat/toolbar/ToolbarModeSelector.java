/*******************************************************************************
 * Copyright (c) 2025 IBM Corporation and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     IBM Corporation - initial API and implementation
 *******************************************************************************/
package org.eclipse.agents.chat.toolbar;

import org.eclipse.agents.Activator;
import org.eclipse.agents.Tracer;
import org.eclipse.agents.chat.ChatView;
import org.eclipse.agents.services.protocol.AcpSchema.SessionMode;
import org.eclipse.agents.services.protocol.AcpSchema.SessionModeState;
import org.eclipse.agents.services.protocol.AcpSchema.SetSessionModeRequest;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.MenuManager;

public class ToolbarModeSelector extends AbstractDynamicToolbarDropdown {

	private SessionModeState modeState;
	private String currentModeId;

	public ToolbarModeSelector(ChatView view) {
		super("Mode", "Select a mode", view);
		setEnabled(false);
	}

	public void setModeState(SessionModeState modeState) {
		this.modeState = modeState;
		if (modeState != null && modeState.currentModeId() != null) {
			this.currentModeId = modeState.currentModeId();
			for (SessionMode mode : modeState.availableModes()) {
				if (mode.id().equals(currentModeId)) {
					updateText(mode.name());
					break;
				}
			}
			setEnabled(true);
		} else {
			setEnabled(false);
		}
	}

	public void updateCurrentMode(String modeId) {
		this.currentModeId = modeId;
		if (modeState != null && modeState.availableModes() != null) {
			for (SessionMode mode : modeState.availableModes()) {
				if (mode.id().equals(modeId)) {
					updateText(mode.name());
					break;
				}
			}
		}
	}

	@Override
	protected void fillMenu(MenuManager menuManager) {
		if (modeState == null || modeState.availableModes() == null) {
			return;
		}
		for (SessionMode mode : modeState.availableModes()) {
			Action action = new Action(mode.name(), Action.AS_RADIO_BUTTON) {
				@Override
				public void run() {
					selectMode(mode);
				}
			};
			action.setChecked(mode.id().equals(currentModeId));
			menuManager.add(action);
		}
	}

	private void selectMode(SessionMode mode) {
		if (mode.id().equals(currentModeId)) {
			return;
		}
		currentModeId = mode.id();
		updateText(mode.name());

		ChatView view = getView();
		if (view.getActiveAgent() != null && view.getActiveSessionId() != null) {
			String sessionId = view.getActiveSessionId();
			view.showSystemMessage("⏳ Switching to agent: **" + mode.name() + "**...");

			SetSessionModeRequest request = new SetSessionModeRequest(
					null, mode.id(), sessionId);
			view.getActiveAgent().getAgent().set_mode(request).whenComplete((result, ex) -> {
				Activator.getDisplay().asyncExec(() -> {
					if (ex != null) {
						Tracer.trace().trace(Tracer.ACP, "set_mode error", ex);
						view.showSystemMessage("❌ Failed to switch agent: " + ex.getMessage());
					} else {
						view.showSystemMessage("✅ Now using agent: **" + mode.name() + "**");
					}
				});
			});
		}
	}
}
