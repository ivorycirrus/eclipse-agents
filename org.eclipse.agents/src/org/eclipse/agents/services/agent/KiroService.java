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
package org.eclipse.agents.services.agent;

import java.io.IOException;

import org.eclipse.agents.Tracer;
import org.eclipse.core.runtime.IProgressMonitor;

public class KiroService extends AbstractService {

	public KiroService() {
	}

	@Override
	public String getName() {
		return "Kiro CLI";
	}

	@Override
	public String getId() {
		return "kiro";
	}

	@Override
	public String getFolderName() {
		return "kiro";
	}

	@Override
	public String[] getDefaultStartupCommand() {
		return new String[] {
				getKiroCommand(),
				"acp"
		};
	}

	@Override
	public void checkForUpdates(IProgressMonitor monitor) throws IOException {
		// Kiro CLI is managed externally, no auto-install needed
	}

	@Override
	public Process createProcess() throws IOException {
		String[] startup = getStartupCommand();
		Tracer.trace().trace(Tracer.ACP, String.join(", ", startup));
		ProcessBuilder pb = new ProcessBuilder(startup);
		return pb.start();
	}

	private String getKiroCommand() {
		return System.getProperty("user.home") + "/.local/bin/kiro-cli";
	}
}
