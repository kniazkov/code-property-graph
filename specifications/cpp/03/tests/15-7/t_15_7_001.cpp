#include <cassert>

int main() {
    try {
        throw 1;
    } catch (...) {
        try {
            throw;
        } catch (int) {
            assert(true);
        }
    }
    return 0;
}
