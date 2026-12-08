#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("3");
    std::istream_iterator<int> it(is);
    const int* p = it.operator->();
    assert(*p == 3);
    return 0;
}
