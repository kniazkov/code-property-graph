#include <cassert>

int main() {
    int x = 0;
    bool r = (x == 0) || (++x);
    assert(r && x == 0);
    bool s = (x != 0) || (x == 0);
    assert(s);
    return 0;
}
