#include <ios>

int main() {
    std::fpos<int> p(0);
    p.state(5);
    return (p.state() == 5) ? 0 : 1;
}
