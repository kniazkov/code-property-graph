#include <cassert>
#include <cerrno>

int main() {
    errno = EDOM;
    assert(errno == EDOM);
    return 0;
}
