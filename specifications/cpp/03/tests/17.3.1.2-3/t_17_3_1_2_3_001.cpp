#include <cassert>
#include <iterator>

struct It {
    typedef std::input_iterator_tag iterator_category;
    typedef int value_type;
    typedef std::ptrdiff_t difference_type;
    typedef const int* pointer;
    typedef const int& reference;
    int i;
    It(int n) : i(n) { }
};

bool operator==(It a, It b) { return a.i == b.i; }
bool operator!=(It a, It b) { return a.i != b.i; }
It& operator++(It& a) { ++a.i; return a; }
const int& operator*(const It& a) { static int v; v = a.i; return v; }

int main() {
    It first(0);
    It last(3);
    assert(std::distance(first, last) == 3);
    return 0;
}
