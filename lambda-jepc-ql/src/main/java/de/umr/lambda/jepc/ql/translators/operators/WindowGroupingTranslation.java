package de.umr.lambda.jepc.ql.translators.operators;

import org.kohsuke.MetaInfServices;

import de.umr.jepc.v2.api.epa.window.CountWindow;
import de.umr.jepc.v2.api.epa.window.TimeWindow;
import de.umr.jepc.v2.api.epa.window.Window;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.WindowGrouping;
import de.umr.lambda.ql.operators.windows.JumpingWindow;

/**
 * @author amorgen
 * 06.03.2019 11:52
 */
@MetaInfServices
public class WindowGroupingTranslation implements OperatorTranslation<WindowGrouping> {

    @Override
    public Window translate(WindowGrouping operator, QueryCompiler compiler) {
        if(operator.getWindow() instanceof JumpingWindow){
            JumpingWindow window = (JumpingWindow) operator.getWindow();
            if(window.getType().equals(JumpingWindow.Type.TIME)){
                return new TimeWindow(
                        compiler.compile(operator.getInput()),
                        window.getSize(),
                        window.getJumpSize()
                );
            } else if(window.getType().equals(JumpingWindow.Type.COUNT)){
                return new CountWindow(
                        compiler.compile(operator.getInput()),
                        window.getSize(),
                        window.getJumpSize()
                );
            }

        }
        throw new UnsupportedOperationException("No such window type");
    }

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Class<WindowGrouping> getSourceClass() {
		return WindowGrouping.class;
	}
    
    
}
