package com.diamon.calculo;

import com.diamon.calculo.model.AnalysisResult;
import com.diamon.calculo.model.FrameElement;
import com.diamon.calculo.model.LoadPattern;
import com.diamon.calculo.model.SectionProfile;
import com.diamon.calculo.model.StructuralMaterial;
import com.diamon.calculo.model.StructuralModel;
import com.diamon.calculo.model.StructuralNode;
import com.diamon.calculo.terminal.TerminalCommandParser;

import org.junit.Test;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class StructuralModelTest {

    @Test
    public void generatesValidTclAndPythonScripts() {
        StructuralModel model = new StructuralModel();
        StructuralNode n1 = new StructuralNode(1, 0.0, 0.0, 0.0);
        n1.setFixed(true, true, true);
        n1.fixRZ = true;
        model.addNode(n1);
        model.addNode(new StructuralNode(2, 10.0, 0.0, 0.0));
        model.addMaterial(StructuralMaterial.elastic(1, 2.0e8));
        model.addSection(SectionProfile.rectColumn300(1));
        model.addElement(new FrameElement(1, 1, 2, 1, 1));
        LoadPattern lp = new LoadPattern(1, "Live", "Live");
        lp.addLoad(2, 0.0, -100.0, 0.0);
        model.addLoadPattern(lp);

        String tcl = model.generateTclScript();
        assertTrue(tcl.contains("model BasicBuilder -ndm 2 -ndf 3"));
        assertTrue(tcl.contains("element elasticBeamColumn 1 1 2"));
        assertTrue(tcl.contains("analyze 1"));

        String py = model.generatePyScript();
        assertTrue(py.contains("import opensees as ops"));
        assertTrue(py.contains("ops.model('basic', '-ndm', 2, '-ndf', 3)"));
        assertTrue(py.contains("ops.analyze(1)"));
    }

    @Test
    public void parsesDisplacementsAndForcesFromOpenSeesOutput() {
        String sample = "DISP 1 0.0 0.0 0.0\n"
                + "DISP 2 0.0 -1.66666666666667 0.0\n"
                + "FORCE 1 0.0 100.0 0.0 0.0 -1000.0 0.0\n";
        AnalysisResult res = AnalysisResult.parseOpenSeesOutput(sample);
        assertNotNull(res.getNodeDisplacements().get(2));
        assertEquals(-1.66666666666667, res.getNodeDisplacements().get(2)[1], 1e-12);
        assertEquals(1.66666666666667, res.getMaxDisplacement(), 1e-12);
        assertEquals(1000.0, res.getMaxMoment(), 1e-9);
    }

    @Test
    public void terminalParserSupportsHelpAndSandboxChecks() {
        File tmp = new File(System.getProperty("java.io.tmpdir"));
        TerminalCommandParser parser = new TerminalCommandParser(tmp, null);
        TerminalCommandParser.CommandResult help = parser.execute("help");
        assertTrue(help.success);
        assertTrue(help.output.contains("run-py"));
        assertTrue(help.output.contains("run-test-mumps"));
        assertTrue(help.output.contains("run-test-draw"));

        TerminalCommandParser.CommandResult unknown = parser.execute("nonexistent-cmd");
        assertFalse(unknown.success);
    }
}
