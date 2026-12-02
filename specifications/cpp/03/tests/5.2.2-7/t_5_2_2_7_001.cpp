#include <cassert>
#include <cstdarg>

int sum(int count, ...) {
    va_list arguments;
    va_start(arguments, count);
    int total = 0;
    for (int i = 0; i < count; ++i) {
        total += va_arg(arguments, int);
    }
    va_end(arguments);
    return total;
}

int main() {
    assert(sum(2, 3, 4) == 7);
    return 0;
}
