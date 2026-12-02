void f() {
    struct Local { int x; };
    Local value;
    (void)value;
}

int main() {
    f();
    return 0;
}
