package kz.iitu.banker.ui;

import javafx.collections.ObservableSet;
import javafx.scene.Node;
import kz.iitu.banker.model.DocumentKind;

/** Что окно заявок может просить у рабочего стола: открыть/закрыть документ клиента. */
public interface DocHost {
    void toggleDocument(DocumentKind kind, Node source);

    ObservableSet<DocumentKind> openDocuments();
}
