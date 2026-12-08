#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostreambuf_iterator<char> it(os);
    *it = 'a';
    *it = 'b';
    assert(os.str() == "ab");
    return 0;
}
