int main() {
    int got = 0;
    try {
        try { throw 1; }
        catch (int) {
            try { throw 2; }
            catch (int) { throw; }
        }
    } catch (int v) { got = v; }
    return (got == 2) ? 0 : 1;
}
