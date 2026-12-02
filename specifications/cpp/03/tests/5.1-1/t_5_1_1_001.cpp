#include <cassert>

int global = 1;

int main() {
    int local = 2;
    assert(local == 2);
    assert((local) == 2);
    assert(::global == 1);
    return 0;
}
