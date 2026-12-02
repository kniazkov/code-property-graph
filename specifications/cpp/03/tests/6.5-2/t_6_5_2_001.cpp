#include <cassert>

int main() {
    int count = 0;
    for (int i = 0; i < 3; i++) {
        int local = i;
        count += local;
    }
    assert(count == 3);
    return 0;
}
