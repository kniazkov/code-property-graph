int main() {
    int r = 0;
    try { throw 42; }
    catch (int v) { r = v; }
    return (r == 42) ? 0 : 1;
}
