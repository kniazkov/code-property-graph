#include <exception>
int main() {
    int stage = 0;
    try {
        try { throw 5; }
        catch (int) {
            stage = 1;
            if (std::uncaught_exception()) return 2;
            throw;
        }
    } catch (int v) {
        if (v == 5) stage = 2;
    }
    return (stage == 2) ? 0 : 1;
}
