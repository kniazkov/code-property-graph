#include <cstdlib>
#include <exception>
void on_term() { std::exit(0); }
struct SetTerm { SetTerm() { std::set_terminate(on_term); } } setterm;
struct NS { NS() { throw 1; } };
NS ns;
int main() try { return 1; } catch (...) { return 2; }

