#include <cassert>

extern int shared;
int shared = 1;

int main() {
    assert(shared == 1);
    return 0;
}
