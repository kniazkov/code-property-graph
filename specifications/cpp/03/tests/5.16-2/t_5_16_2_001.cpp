#include <cassert>

int main() {
    int r = true ? 5 : throw 1;
    assert(r == 5);
    return 0;
}
