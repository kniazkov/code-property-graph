#include <cassert>

int main() {
    int i = 1;
    int& r = i;
    r = 2;
    assert(i == 2);
    return 0;
}
