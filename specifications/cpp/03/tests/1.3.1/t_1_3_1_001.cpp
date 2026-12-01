#include <cassert>

#define TWICE(x) ((x) + (x))

template <typename T>
struct Box {};

int identity(int value) { return value; }

int main() {
    int result = identity(TWICE(2));
    Box<int> box;
    (void)box;

    try {
        throw result;
    } catch (int value) {
        assert(value == 4);
    }

    return 0;
}
