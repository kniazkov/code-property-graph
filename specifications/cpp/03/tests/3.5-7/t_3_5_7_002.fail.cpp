namespace X {
    void middle();
}

void X::middle() {
    extern void helper();
    helper();
}

void call() {
    X::helper();
}

void X::helper() { }
