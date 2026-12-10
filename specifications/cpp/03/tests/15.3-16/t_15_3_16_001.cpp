void f() try {
    throw 1;
} catch (int) {
}
int main() {
    f();
    return 0;
}
