namespace X {
    void middle();
}

void X::middle() {
    extern void helper();
    helper();
}

void X::helper() { }

int main() {
    X::middle();
    return 0;
}
