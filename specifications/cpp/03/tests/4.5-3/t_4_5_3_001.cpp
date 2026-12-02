#include <cassert>

struct Flags {
    unsigned int low : 3;
};

int main() {
    Flags f;
    f.low = 5;
    int promoted = f.low;
    assert(promoted == 5);
    return 0;
}
