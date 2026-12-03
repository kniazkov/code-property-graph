#include <cassert>

int main() {
    int i = 1;
    ++i;
    assert(i == 2);
    i++;
    assert(i == 3);
    return 0;
}
