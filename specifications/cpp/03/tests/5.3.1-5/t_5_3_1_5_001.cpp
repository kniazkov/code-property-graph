#include <cassert>

int pick(int) {
    return 1;
}

int pick(double) {
    return 2;
}

int main() {
    int (*chosen)(int) = &pick;
    assert(chosen(0) == 1);
    return 0;
}
