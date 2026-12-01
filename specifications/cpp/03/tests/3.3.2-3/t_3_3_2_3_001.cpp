#include <cassert>

int main() {
    int caught = 0;
    try {
        throw 7;
    } catch (int code) {
        caught = code;
    }
    assert(caught == 7);
    return 0;
}
