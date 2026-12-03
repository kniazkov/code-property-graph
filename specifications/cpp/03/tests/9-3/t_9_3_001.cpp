#include <cassert>

struct Empty { };

int main() {
    assert(sizeof(Empty) >= 1);
    return 0;
}
