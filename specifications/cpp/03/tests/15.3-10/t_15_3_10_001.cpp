#include <cstdlib>
#include <exception>
void on_term() { std::exit(0); }
int main() {
    std::set_terminate(on_term);
    try { throw 1; }
    catch (double) { return 1; }
    return 2;
}
