#include <cassert>

typedef int Count;
Count total = 0;
extern int total;

int main() {
    assert(total == 0);
    return 0;
}
