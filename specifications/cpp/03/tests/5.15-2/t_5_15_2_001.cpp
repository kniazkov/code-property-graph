#include <cassert>

int main() {
    int x = 0;
    bool r = (++x == 1) || (++x == 2);
    assert(r && x == 1);
    return 0;
}
