int main() {
    int r = 0;
    try {
        try { throw 1; }
        catch (int) { r = 1; }
    } catch (...) { r = 2; }
    return (r == 1) ? 0 : 1;
}
