#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("r");
    std::istreambuf_iterator<char> it(is);
    assert(*it == 'r');
    assert(*it == 'r');
    return 0;
}
