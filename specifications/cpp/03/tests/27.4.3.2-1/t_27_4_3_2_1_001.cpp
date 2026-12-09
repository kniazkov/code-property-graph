#include <ios>

int main() {
    std::fpos<int> p(0);
    std::streamoff o = 5;
    std::fpos<int> q = p + o;
    return ((q - p) == o) ? 0 : 1;
}
