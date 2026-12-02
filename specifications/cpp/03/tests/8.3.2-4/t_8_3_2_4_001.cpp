#include <cassert>

int main() {
    int i = 4;
    int& r = i;
    assert(r == 4);
    return 0;
}
