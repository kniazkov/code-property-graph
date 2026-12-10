int main() {
    int r = 0;
    try {
        try { throw 'c'; }
        catch (int) { r = 1; }
    } catch (char) { r = 2; }
    return (r == 2) ? 0 : 1;
}
