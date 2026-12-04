#include <cassert>

int main() {
    try {
        throw 1;
    } catch (...) {
        try {
            throw;
        } catch (int x) {
            assert(x == 1);
        }
    }
    return 0;
}
