#include <cstdlib>
#include <exception>
void on_term() { std::exit(0); }
int main() {
    std::set_terminate(on_term);
    throw;
    return 1;
}
