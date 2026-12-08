#include <cassert>
#include <iterator>

int main() {
    std::istream_iterator<int> e;
    std::istream_iterator<int> f;
    assert(e == f);
    return 0;
}
