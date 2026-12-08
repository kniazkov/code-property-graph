#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("k");
    std::istreambuf_iterator<char> it(is);
    assert(*it == 'k');
    return 0;
}
