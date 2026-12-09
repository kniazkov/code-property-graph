int main() {
    int x = 9;
    int* got = 0;
    try { throw &x; }
    catch (int p[]) { got = p; }
    return (got == &x) ? 0 : 1;
}
