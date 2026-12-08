#include <cassert>
#include <iterator>

int main() {
    std::istreambuf_iterator<char> a;
    std::istreambuf_iterator<char> b;
    assert(a == b);
    return 0;
}
