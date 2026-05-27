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

import org.eclipse.agents.Tracer;
import org.eclipse.agents.chat.ChatView;
import org.eclipse.agents.services.protocol.AcpSchema.ModelInfo;
import org.eclipse.agents.services.protocol.AcpSchema.SessionModelState;
import org.eclipse.agents.services.protocol.AcpSchema.SetSessionModelRequest;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.MenuManager;

public class ToolbarModelSelector extends AbstractDynamicToolbarDropdown {

	private SessionModelState modelState;
	private String currentModelId;

	public ToolbarModelSelector(ChatView view) {
		super("Model", "Select a model", view);
		setEnabled(false);
	}

	public void setModelState(SessionModelState modelState) {
		this.modelState = modelState;
		if (modelState != null && modelState.currentModelId() != null) {
			this.currentModelId = modelState.currentModelId();
			// Find display name for current model
			for (ModelInfo model : modelState.availableModels()) {
				if (model.modelId().equals(currentModelId)) {
					updateText(model.name());
					break;
				}
			}
			setEnabled(true);
		} else {
			setEnabled(false);
		}
	}

	@Override
	protected void fillMenu(MenuManager menuManager) {
		if (modelState == null || modelState.availableModels() == null) {
			return;
		}
		for (ModelInfo model : modelState.availableModels()) {
			Action action = new Action(model.name(), Action.AS_RADIO_BUTTON) {
				@Override
				public void run() {
					selectModel(model);
				}
			};
			action.setChecked(model.modelId().equals(currentModelId));
			menuManager.add(action);
		}
	}

	private void selectModel(ModelInfo model) {
		if (model.modelId().equals(currentModelId)) {
			return;
		}
		currentModelId = model.modelId();
		updateText(model.name());

		ChatView view = getView();
		if (view.getActiveAgent() != null && view.getActiveSessionId() != null) {
			SetSessionModelRequest request = new SetSessionModelRequest(
					null,
					model.modelId(),
					view.getActiveSessionId());
			view.getActiveAgent().getAgent().set_model(request).whenComplete((result, ex) -> {
				if (ex != null) {
					Tracer.trace().trace(Tracer.ACP, "set_model error", ex);
				}
			});
		}
	}
}
