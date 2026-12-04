#include <cassert>
#include <cerrno>

int main() {
    errno = 0;
    assert(errno == 0);
    return 0;
}
