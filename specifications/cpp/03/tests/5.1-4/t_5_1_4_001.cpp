#include <cassert>

int global = 4;

int main() {
    assert(::global == 4);
    return 0;
}
